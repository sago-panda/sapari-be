package com.sapari.live.infrastructure.media;

import io.livekit.server.AccessToken;
import io.livekit.server.AudioMixing;
import io.livekit.server.CanPublish;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanSubscribe;
import io.livekit.server.EgressServiceClient;
import io.livekit.server.IngressServiceClient;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import io.livekit.server.RoomServiceClient;
import livekit.LivekitEgress.EgressInfo;
import livekit.LivekitEgress.EgressStatus;
import livekit.LivekitEgress.EncodingOptions;
import livekit.LivekitEgress.EncodingOptionsPreset;
import livekit.LivekitEgress.S3Upload;
import livekit.LivekitEgress.SegmentedFileOutput;
import livekit.LivekitEgress.SegmentedFileProtocol;
import livekit.LivekitIngress.IngressInfo;
import livekit.LivekitIngress.IngressInput;
import livekit.LivekitIngress.IngressState;
import livekit.LivekitModels.Room;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import retrofit2.Call;
import retrofit2.Response;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import com.sapari.live.application.port.EgressSummary;
import com.sapari.live.application.port.HlsEgressResult;
import com.sapari.live.application.port.IngressResult;
import com.sapari.live.application.port.IngressSummary;
import com.sapari.live.application.port.LiveMediaManager;
import com.sapari.live.application.port.MasterPlaylistPublisher;
import com.sapari.live.application.port.RoomSummary;
import com.sapari.live.application.port.SfuRoomResult;
import com.sapari.live.domain.exception.LiveMediaException;
import com.sapari.live.infrastructure.config.LiveKitProperties;
import com.sapari.global.time.TimeProvider;
import com.sapari.global.validator.UrlValidator;

@Slf4j
@Component
@RequiredArgsConstructor
public class LiveKitMediaManager implements LiveMediaManager {

    private final RoomServiceClient roomServiceClient;
    private final LiveKitProperties liveKitProperties;
    private static final int EMPTY_TIMEOUT = 300;
    private static final int MAX_PARTICIPANTS = 1000;
    private static final String LAYOUT = "speaker-dark";
    // 업로더 미등록(= ABR 불가)이거나 master 업로드가 실패했을 때 강등해서 서빙하는 대표 화질.
    // 업로더가 있으면 publishMaster 가 master.m3u8 을 게시하고 그 URL 을 쓴다.
    private static final HlsRendition DEFAULT_RENDITION = HlsRendition.P720;
    private static final String INGRESS_NAME_PREFIX = "rtmp-";
    private final EgressServiceClient egressServiceClient;
    private final IngressServiceClient ingressServiceClient;
    // master 업로더(NCP 어댑터)는 링크 확정 후 빈으로 등록 — 없으면 720p 강등(ObjectProvider로 선택 주입)
    private final ObjectProvider<MasterPlaylistPublisher> masterPlaylistPublisher;
    private final TimeProvider timeProvider;

    @Override
    public SfuRoomResult createRoom(UUID roomId){
        try{
            Response<Room> response = roomServiceClient.createRoom(
                    roomId.toString(),
                    EMPTY_TIMEOUT,
                    MAX_PARTICIPANTS
            ).execute();

            if (!response.isSuccessful() || response.body() == null) {
                log.error("LiveKit 룸 생성 실패: roomId={}, code={}, message={}",
                        roomId, response.code(), response.message());
                throw new LiveMediaException("SFU 룸 생성 실패: " + roomId);
            }

            Room room = response.body();
            log.info("LiveKit 룸 생성 완료: roomId={}", roomId);
            return new SfuRoomResult(room.getName(), room.getMaxParticipants(), true);
        } catch (IOException e){
            log.error("LiveKit 룸 생성 실패: roomId={}", roomId, e);
            throw new LiveMediaException("SFU 룸 생성 실패: " + roomId, e);
        }
    }

    /**
     * 방송자 토큰 생성 과정
     * accessToken의 기본 ttl이 6시간이므로 생략
     */
    @Override
    public String issueSellerToken(UUID roomId, UUID sellerId){
        AccessToken accessToken = new AccessToken(liveKitProperties.apiKey(), liveKitProperties.apiSecret());
        accessToken.setName(sellerId.toString());
        accessToken.setIdentity(sellerId.toString());

        accessToken.addGrants(
                new RoomJoin(true),
                new RoomName(roomId.toString()),
                new CanPublish(true),
                new CanSubscribe(true),
                new CanPublishData(true)
        );

        return accessToken.toJwt();
    }

    /**
     * RTMP Ingress 발급 — OBS/전문 인코더가 push 할 수 있는 rtmpUrl·streamKey 를 생성한다.
     * ingress 는 roomId 기준으로 방에 묶이며(입력 시 방 자동 생성), 판별자 identity 는 sellerId 로 둔다.
     * streamKey 는 자격증명이라 로깅하지 않고 {@link IngressResult}로 1회 반환한다(재조회는 listIngress).
     */
    @Override
    public IngressResult createIngress(UUID roomId, UUID sellerId){
        try {
            Response<IngressInfo> response = ingressServiceClient.createIngress(
                    ingressName(roomId),   // name — 라벨 + 생성 시각(ingressCreatedAt), 방 바인딩은 roomName 이 담당
                    roomId.toString(),     // roomName — 이 ingress 가 publish 할 방
                    sellerId.toString(),   // participantIdentity
                    sellerId.toString(),   // participantName
                    IngressInput.RTMP_INPUT
            ).execute();

            if (!response.isSuccessful() || response.body() == null) {
                log.error("LiveKit Ingress 생성 실패: roomId={}, code={}, message={}",
                        roomId, response.code(), response.message());
                throw new LiveMediaException("RTMP Ingress 생성에 실패했습니다: " + roomId);
            }

            IngressInfo info = response.body();
            // IngressResult 도 같은 검증을 하지만 그건 raw IllegalArgumentException 이라 여기서 도메인
            // 예외로 번역한다(어댑터가 인프라 예외를 번역한다는 계약). record 쪽은 마지막 그물로 남긴다.
            if (info.getIngressId() == null || info.getIngressId().isBlank()) {
                log.error("LiveKit 이 빈 ingressId 를 반환: roomId={}", roomId);
                throw new LiveMediaException("발급된 ingressId 가 비어 있습니다: " + roomId);
            }
            // streamKey 는 자격증명 — 로그에 남기지 않는다(ingressId/url 만 기록).
            log.info("RTMP Ingress 생성: roomId={}, ingressId={}", roomId, info.getIngressId());
            return new IngressResult(info.getIngressId(), info.getUrl(), info.getStreamKey());
        } catch (IOException e) {
            log.error("LiveKit Ingress 생성 통신 오류: roomId={}", roomId, e);
            throw new LiveMediaException("RTMP Ingress 생성 중 통신 오류: " + roomId, e);
        }
    }

    /**
     * 시작 시점 랑데부 판정용 — 이 방에서 송출 중인 ingress 의 id (실패 시 빈 목록, 포트 javadoc 참고).
     *
     * <p>실패를 삼키는 건 여기 하나뿐이다. 조회가 흔들렸다고 판매자의 방송 시작을 깨뜨리지 않기 위함이고,
     * 승격을 못 하고 {@code Ready} 로 남는 건 {@code ingress_started} webhook 과 Ready 고착 정리 잡이 받는다.
     */
    @Override
    public List<String> publishingIngressIdsOrEmpty(UUID roomId){
        try {
            Response<List<IngressInfo>> response = ingressServiceClient.listIngress(roomId.toString()).execute();
            if (!response.isSuccessful() || response.body() == null) {
                // 빈 목록으로 수렴시키는 실패 방향은 그대로 둔다(포트 계약) — 다만 401/403/5xx 는
                // 예외도 안 나고 로그도 없어 오설정을 진단할 수단이 아예 없었다. 신호만 남긴다.
                log.warn("RTMP ingress 송출 조회 실패 — 비활성으로 간주: roomId={}, code={}",
                        roomId, response.code());
                return List.of();
            }
            List<IngressInfo> ingresses = response.body();
            return ingresses.stream()
                    .filter(this::isPublishing)
                    .map(IngressInfo::getIngressId)
                    .toList();
        } catch (Exception e) {
            // 활성으로 단정하지 않고 빈 목록. OBS 선연결 + 조회 실패가 겹치면 재전송될 이벤트가 없어
            // Ready 로 남을 수 있는데, 그건 Ready 고착 정리 잡이 승격시킨다.
            log.warn("RTMP ingress 송출 조회 실패 — 비활성으로 간주: roomId={}", roomId, e);
            return List.of();
        }
    }

    /**
     * {@link #publishingIngressIdsOrEmpty(UUID)} 와 같은 조회지만 실패를 예외로 올리고, 불리언이 아니라 이 방의 ingress 를
     * 전부(송출 여부와 함께) 돌려준다 — 호출자가 방의 ingress_id 와 대조하고, "등록은 됐지만 송출 안 함"과
     * "LiveKit 이 이 방의 ingress 를 아예 모름"을 구분할 수 있도록. 포트 javadoc 참고.
     */
    @Override
    public List<IngressSummary> listRoomIngress(UUID roomId){
        try {
            Response<List<IngressInfo>> response = ingressServiceClient.listIngress(roomId.toString()).execute();
            if (!response.isSuccessful()) {
                log.error("RTMP ingress 송출 조회 실패: roomId={}, code={}", roomId, response.code());
                throw new LiveMediaException("ingress 송출 여부 조회에 실패했습니다: " + roomId);
            }
            // 성공 응답의 null body 는 "내용 없음"이지 실패가 아니다 — 실패는 위에서 걸렀다.
            // 합쳐서 예외로 올리면 ingress 가 아예 없는 방(= 만료 대상의 전형)마다 회차가 죽는다.
            if (response.body() == null) {
                return List.of();
            }
            return response.body().stream()
                    .map(this::toSummary)
                    .toList();
        } catch (LiveMediaException e) {
            throw e;
        } catch (Exception e) {
            log.error("RTMP ingress 송출 조회 오류: roomId={}", roomId, e);
            throw new LiveMediaException("ingress 송출 여부 조회 중 오류: " + roomId, e);
        }
    }

    /**
     * HLS Egress 시작 — 1080p/720p/360p 세 화질을 각각 독립 egress로 띄운다.
     * 방송 -> (화질별) S3 경로 -> CDN. 화질을 묶는 master.m3u8 은 {@link #publishMaster} 가 게시하며,
     * 업로더 빈이 없으면 비기본 화질을 아예 시작하지 않고 720p 단일로 강등한다.
     */
    @Override
    public HlsEgressResult startHlsEgress(UUID roomId){
        LiveKitProperties.S3 s3 = liveKitProperties.s3();
        LiveKitProperties.Hls hls = liveKitProperties.hls();

        //S3 설정 (세 화질이 공유)
        S3Upload s3Upload = S3Upload.newBuilder()
                .setBucket(s3.bucket())
                .setAccessKey(s3.accessKey())
                .setSecret(s3.secretKey())
                .setRegion(s3.region())
                .build();

        String basePath = s3.keyPrefix() + roomId + "/";

        // 업로더(NCP 어댑터)가 없으면 master.m3u8을 못 줘서 ABR 불가 → 기본 화질만 인코딩(1080p·360p 스킵)해
        // "3배 인코딩하고 720p만 서빙"하는 낭비를 막는다. 어댑터 빈이 등록되면 자동으로 전 화질 + master로 전환.
        MasterPlaylistPublisher publisher = masterPlaylistPublisher.getIfAvailable();
        boolean abrEnabled = publisher != null;

        // 시작에 성공한 egressId를 직접 추적 — 보상 시 listEgress 전파 지연(TOCTOU)에 기대지 않고 이들을 바로 중단한다.
        List<String> startedEgressIds = new ArrayList<>();

        try {
            // HlsRendition(단일 출처)을 돌며 화질별 egress를 시작. master.m3u8도 같은 enum을 쓰므로 화질 목록이 항상 일치.
            String defaultEgressId = null;
            for (HlsRendition rendition : HlsRendition.values()) {
                if (!abrEnabled && rendition != DEFAULT_RENDITION) {
                    continue; // ABR 불가 시 비기본 화질은 인코딩하지 않음(낭비 방지)
                }
                String egressId = startRenditionEgress(roomId, s3Upload, basePath + rendition.getPathSegment() + "/",
                        presetFor(rendition), customEncodingFor(rendition), hls.segmentDuration());
                startedEgressIds.add(egressId);
                if (rendition == DEFAULT_RENDITION) {
                    defaultEgressId = egressId;
                }
            }

            // 업로더가 있으면 master.m3u8 게시 후 master URL, 없으면(또는 업로드 실패) 기본 화질 variant 직접 서빙.
            HlsEgressResult result = publishMaster(publisher, hls, basePath, roomId, startedEgressIds, defaultEgressId);
            UrlValidator.validateHlsUrl(result.hlsUrl());
            UrlValidator.validateHlsUrl(result.hlsArchiveUrl());
            log.info("HLS Egress 시작: roomId={}, abrEnabled={}, defaultEgressId={}, hlsUrl={}",
                    roomId, abrEnabled, defaultEgressId, result.hlsUrl());

            // egressId 는 대표(720p) 1건만 보존 — 중단은 room 기준 일괄 처리(stopHlsEgress)라 전 화질 ID 저장 불필요.
            return result;
        } catch (RuntimeException e) {
            // 일부 화질만 시작된 상태에서 실패 → 추적한 egressId를 직접 중단(전파 지연 회피) 후, listEgress로 누락분 보강.
            log.error("HLS Egress 다중 화질 시작 실패 → 시작분 {}건 보상 중단: roomId={}", startedEgressIds.size(), roomId, e);
            startedEgressIds.forEach(egressId -> safeStopEgress(roomId, egressId));
            stopHlsEgress(roomId);
            // 인프라 예외(예: URL 검증 IllegalArgumentException)는 도메인 예외로 번역해 누출 방지(AGENTS Errors 규칙).
            if (e instanceof LiveMediaException) {
                throw e;
            }
            throw new LiveMediaException("HLS Egress 시작 실패: " + roomId, e);
        }
    }

    /**
     * 업로더가 있으면 master.m3u8을 게시하고 master URL을 반환한다.
     * 업로더 미등록(링크 전)이거나 업로드 실패 시 기본 화질 variant URL로 강등한다(방송은 정상, ABR만 비활성).
     * 업로드 실패 시에는 어차피 참조되지 않을 비기본 화질 egress를 중단해 잔여 비용(3배 인코딩)을 막는다.
     *
     * <p>다시보기는 {@code archive-master.m3u8}({@link MasterPlaylistGenerator#generateArchive()} — variant 가
     * EVENT 플레이리스트)을 쓴다. 두 master 를 순차로 게시하므로 둘 다 성공해야 ABR 이고, 하나라도 실패하면
     * 두 URL 모두 720p 로 강등한다. 게시 1회의 15초 상한({@link MasterPlaylistPublisher})이 두 번이라 최대
     * 30초다 — 시작 전체의 예산이 아니다.
     */
    private HlsEgressResult publishMaster(MasterPlaylistPublisher publisher, LiveKitProperties.Hls hls, String basePath,
                                 UUID roomId, List<String> startedEgressIds, String defaultEgressId) {
        if (publisher != null) {
            try {
                String masterKey = basePath + "master.m3u8";
                String archiveMasterKey = basePath + "archive-master.m3u8";
                publisher.publish(archiveMasterKey, MasterPlaylistGenerator.generateArchive());
                publisher.publish(masterKey, MasterPlaylistGenerator.generate());
                return new HlsEgressResult(defaultEgressId, hls.cdnBaseUrl() + "/" + masterKey,
                        hls.cdnBaseUrl() + "/" + archiveMasterKey);
            } catch (RuntimeException e) {
                // master 업로드 실패 → ABR 불가. 참조되지 않을 비기본 화질 egress를 중단하고 720p로 강등(방송은 정상).
                log.warn("master.m3u8 업로드 실패 → 비기본 화질 egress 중단 + 720p 강등: basePath={}", basePath, e);
                stopNonDefaultEgresses(roomId, startedEgressIds, defaultEgressId);
            }
        }
        return new HlsEgressResult(defaultEgressId,
                hls.cdnBaseUrl() + "/" + basePath + DEFAULT_RENDITION.variantPlaylistPath(),
                hls.cdnBaseUrl() + "/" + basePath + DEFAULT_RENDITION.archivePlaylistPath());
    }

    /** 기본 화질을 제외한 시작분 egress를 best-effort 중단(업로드 실패로 ABR 강등 시 잔여 비용 차단). */
    private void stopNonDefaultEgresses(UUID roomId, List<String> startedEgressIds, String defaultEgressId) {
        for (String egressId : startedEgressIds) {
            if (!egressId.equals(defaultEgressId)) {
                safeStopEgress(roomId, egressId);
            }
        }
    }

    /**
     * 단일 화질 egress 시작. preset 또는 customOptions 중 정확히 하나만 비-null로 전달한다.
     */
    private String startRenditionEgress(
            UUID roomId, S3Upload s3Upload, String renditionPath,
            EncodingOptionsPreset preset, EncodingOptions customOptions, int segmentDuration) {

        // filename_prefix·playlist_name·live_playlist_name 세 필드 모두에 화질 경로를 포함한다.
        // SPR-147 로컬 egress 실측: 세 필드가 서로 독립으로 해석되어 세그먼트와 두 플레이리스트가
        // 모두 {basePath}{rendition}/ 아래에 함께 떨어진다.
        //
        // playlist_name 과 live_playlist_name 은 서로 달라야 한다 — 같으면 LiveKit 이
        // "live_playlist_name cannot be identical to playlist_name" 으로 요청을 거부한다(invalid_argument).
        // 시청자가 받는 것은 슬라이딩 윈도우인 live 쪽이라 그쪽이 index.m3u8 이고
        // ({@link HlsRendition#variantPlaylistPath()} 가 가리키는 경로), 전체(VOD) 목록은 playlist.m3u8 로 둔다.
        // 두 파일의 역할이 다르다 — SPR-147 에서 실측(220 세그먼트 방송, EGRESS_COMPLETE):
        //   index.m3u8    종료 후 마지막 5개만 참조 (슬라이딩 윈도우). 다시보기로는 못 쓴다.
        //   playlist.m3u8 EXT-X-PLAYLIST-TYPE:EVENT + 전체 220개 참조. 이쪽이 아카이브다.
        //
        // ⚠️ playlist.m3u8 을 라이프사이클로 지우면 다시보기가 영구히 불가능해진다. 세그먼트와 수명을 같이 둘 것.
        // 아카이브 URL 은 HlsEgressResult → StreamInfo 로 별도 전달하며 endLive 가 보존한다.
        SegmentedFileOutput hlsOutput = SegmentedFileOutput.newBuilder()
                .setProtocol(SegmentedFileProtocol.HLS_PROTOCOL)
                .setFilenamePrefix(renditionPath + "segment_")
                .setPlaylistName(renditionPath + HlsRendition.ARCHIVE_PLAYLIST_NAME)
                .setLivePlaylistName(renditionPath + HlsRendition.LIVE_PLAYLIST_NAME)
                .setSegmentDuration(segmentDuration)
                .setS3(s3Upload)
                .build();

        try {
            Call<EgressInfo> call = egressServiceClient.startRoomCompositeEgress(
                    roomId.toString(),
                    hlsOutput,
                    LAYOUT,
                    preset,
                    customOptions,
                    false,
                    false,
                    "" //custom base url
                    , AudioMixing.DEFAULT_MIXING
            );

            Response<EgressInfo> response = call.execute();

            if (!response.isSuccessful() || response.body() == null) {
                log.error("LiveKit HLS Egress API 호출 실패: roomId={}, path={}, code={}, message={}",
                        roomId, renditionPath, response.code(), response.message());
                throw new LiveMediaException("HLS Egress 요청에 실패했습니다: " + renditionPath);
            }

            String egressId = response.body().getEgressId();
            log.info("HLS Egress 화질 시작: roomId={}, path={}, egressId={}", roomId, renditionPath, egressId);
            return egressId;

        } catch (IOException e) {
            log.error("LiveKit HLS Egress 통신 중 에러 발생: roomId={}, path={}", roomId, renditionPath, e);
            throw new LiveMediaException("HLS Egress 시작 중 통신 오류: " + roomId + " " + renditionPath, e);
        }
    }

    /** LiveKit 프리셋이 있는 화질은 프리셋을, 없는 화질(360p)은 null을 반환(→ customEncodingFor 사용). */
    private EncodingOptionsPreset presetFor(HlsRendition rendition) {
        return switch (rendition) {
            case P1080 -> EncodingOptionsPreset.H264_1080P_30;
            case P720 -> EncodingOptionsPreset.H264_720P_30;
            case P360 -> null;
        };
    }

    /** 프리셋이 없는 화질만 커스텀 EncodingOptions를 구성(현재 360p). 프리셋 화질은 null. */
    private EncodingOptions customEncodingFor(HlsRendition rendition) {
        return switch (rendition) {
            case P1080, P720 -> null;
            case P360 -> EncodingOptions.newBuilder()
                    .setWidth(rendition.getWidth())
                    .setHeight(rendition.getHeight())
                    .setFramerate(rendition.getFramerate())
                    .setVideoBitrate(rendition.getVideoBitrateKbps())
                    .setAudioBitrate(rendition.getAudioBitrateKbps())
                    .build();
        };
    }

    /**
     * s3 기록 종료. 한 방송은 1080p/720p/360p egress가 동시에 떠 있으므로,
     * room의 active egress를 모두 조회해 일괄 중단한다(고아 egress 정리 포함).
     */
    @Override
    public void stopHlsEgress(UUID roomId){
        try {
            Response<List<EgressInfo>> response = egressServiceClient.listEgress(roomId.toString()).execute();
            if (!response.isSuccessful() || response.body() == null) {
                log.error("HLS Egress 목록 조회 실패 — 고아 egress 가능, 수동/배치 복구 필요: roomId={}, code={}",
                        roomId, response.code());
                return;
            }
            List<EgressInfo> egresses = response.body();
            if (egresses.isEmpty()) {
                log.info("중단할 egress 없음: roomId={}", roomId);
                return;
            }
            egresses.stream()
                    .filter(egress -> isStoppable(egress.getStatus()))
                    .forEach(egress -> safeStopEgress(roomId, egress.getEgressId()));
        } catch (Exception e) {
            // listEgress 자체 실패 → 이 방의 egress가 하나도 정리되지 않아 전부 고아가 됨(비용 누수).
            // 종료 트랜잭션은 막지 않되(UX), 알람이 잡도록 error로 올린다. 복구는 reconciliation 배치의 몫.
            log.error("HLS Egress 일괄 중단 실패 — 고아 egress 가능, 수동/배치 복구 필요: roomId={}", roomId, e);
        }
    }

    @Override
    public void stopEgress(UUID roomId, String egressId) {
        safeStopEgress(roomId, egressId);
    }

    private boolean isStoppable(EgressStatus status){
        // ENDING/COMPLETE/FAILED/ABORTED 등은 이미 멈췄거나 멈추는 중 — STARTING/ACTIVE만 우리가 중단한다.
        return status == EgressStatus.EGRESS_STARTING
                || status == EgressStatus.EGRESS_ACTIVE;
    }

    private void safeStopEgress(UUID roomId, String egressId){
        try {
            Response<EgressInfo> response = egressServiceClient.stopEgress(egressId).execute();
            if (!response.isSuccessful()) {
                log.warn("HLS Egress 중단 실패 (이미 중단됐을 수 있음): roomId={}, egressId={}, code={}",
                        roomId, egressId, response.code());
                return;
            }
            log.info("HLS Egress 중단: roomId={}, egressId={}", roomId, egressId);
        } catch (Exception e) {
            log.warn("HLS Egress 중단 실패 (이미 중단됐을 수 있음): roomId={}, egressId={}", roomId, egressId, e);
        }
    }

    /**
     * 방에 묶인 RTMP ingress 일괄 삭제(종료 정리). ingressId 단건이 아니라 roomName(=roomId) 조회로 전부 지워
     * double-prepare 로 생긴 고아 ingress 도 함께 정리한다(stopHlsEgress 와 동일 패턴).
     * best-effort — 실패해도 종료 트랜잭션은 막지 않으며, 잔여 고아는 reconciliation 배치의 몫.
     */
    @Override
    public void deleteIngress(UUID roomId){
        try {
            // Retrofit execute()는 HTTP 비-2xx에서 예외를 던지지 않는다 — isSuccessful 검사 없이는 실패가 은폐된다.
            Response<List<IngressInfo>> response = ingressServiceClient.listIngress(roomId.toString()).execute();
            if (!response.isSuccessful() || response.body() == null) {
                log.error("RTMP Ingress 목록 조회 실패 — 고아 ingress 가능, 수동/배치 복구 필요: roomId={}, code={}",
                        roomId, response.code());
                return;
            }
            List<IngressInfo> ingresses = response.body();
            if (ingresses.isEmpty()) {
                log.info("삭제할 ingress 없음: roomId={}", roomId);
                return;
            }
            // 상한을 두지 않는다 — 하나라도 남으면 OBS 자동 재접속이 닫힌 SFU 방을 되살린다
            // (AGENTS "a survivor lets OBS re-create the room"). 잔재 회수를 고아 정리 잡으로
            // 미루면 그 사이 좀비 방이 산다.
            ingresses.forEach(ingress -> safeDeleteIngress(roomId, ingress.getIngressId()));
        } catch (Exception e) {
            // listIngress 자체 실패 → 이 방의 ingress가 정리되지 않아 고아가 됨. 알람이 잡도록 error로 올린다.
            log.error("RTMP Ingress 일괄 삭제 실패 — 고아 ingress 가능, 수동/배치 복구 필요: roomId={}", roomId, e);
        }
    }

    /**
     * ingress 단건 삭제(고아 정리 배치). 방 단위 삭제와 달리 지목한 하나만 지운다 — 배치가 지우려는 고아 옆에
     * 살아 있어야 할 ingress 가 있을 수 있다. 정리 계열이라 best-effort(실패해도 다음 회차가 다시 시도).
     */
    @Override
    public void deleteIngress(UUID roomId, String ingressId){
        safeDeleteIngress(roomId, ingressId);
    }

    private void safeDeleteIngress(UUID roomId, String ingressId){
        try {
            Response<IngressInfo> response = ingressServiceClient.deleteIngress(ingressId).execute();
            if (!response.isSuccessful()) {
                log.warn("RTMP Ingress 삭제 실패 (이미 삭제됐을 수 있음): roomId={}, ingressId={}, code={}",
                        roomId, ingressId, response.code());
                return;
            }
            log.info("RTMP Ingress 삭제: roomId={}, ingressId={}", roomId, ingressId);
        } catch (Exception e) {
            log.warn("RTMP Ingress 삭제 실패 (이미 삭제됐을 수 있음): roomId={}, ingressId={}", roomId, ingressId, e);
        }
    }

    /**
     * sfu room 삭제
     */
    @Override
    public void closeRoom(String sfuRoomId){
        try{
            Response<Void> response = roomServiceClient.deleteRoom(sfuRoomId).execute();
            if (!response.isSuccessful()) {
                log.warn("LiveKit 룸 삭제 실패 (이미 삭제됐을 수 있음): sfuRoomId={}, code={}",
                        sfuRoomId, response.code());
                return;
            }
            log.info("LiveKit 룸 삭제: sfuRoomId={}", sfuRoomId);
        }catch (Exception e){
            log.warn("LiveKit 룸 삭제 실패 (이미 삭제됐을 수 있음): sfuRoomId={}", sfuRoomId, e);
        }
    }

    /**
     * SFU 방 전체 조회 — 고아 정리 배치 전용. {@code listAllIngress} 와 같은 fail-closed 규칙.
     *
     * <p>생성 시각은 <b>초</b>({@code creationTime})와 <b>밀리초</b>({@code creationTimeMs}) 두 필드가 있는데
     * <b>초 쪽을 쓴다</b>. 밀리초는 나중에 추가된 필드라 서버 버전에 따라 안 채워질 수 있고, 그러면 0 →
     * 나이를 모름 → 전건 skip 이 되어 <b>이 잡이 조용히 아무것도 안 하게</b> 된다(로그는 "전체=N, 닫음=0"
     * 이라 정상으로 보인다). 유예가 분 단위라 밀리초 정밀도는 값어치가 없다.
     *
     * <p>ingress/egress 의 {@code startedAt} 은 <b>나노초</b>다 — {@link #toInstant(long)} 을 여기 쓰면
     * 1970 이 되어 유예가 항상 지난 것으로 읽힌다.
     */
    @Override
    public List<RoomSummary> listAllRooms(){
        try{
            Response<List<Room>> response = roomServiceClient.listRooms(null).execute();
            if(!response.isSuccessful() || response.body() == null){
                log.error("LiveKit 룸 전체 조회 실패: code={}, message={}", response.code(), response.message());
                throw new LiveMediaException("SFU 룸 전체 조회에 실패했습니다.");
            }
            return response.body().stream()
                    .map(room -> new RoomSummary(
                            room.getName(),
                            room.getNumParticipants(),
                            toInstantFromSeconds(room.getCreationTime())
                    ))
                    .toList();
        }catch (LiveMediaException e){
            throw e;
        }catch (Exception e){
            log.error("LiveKit 룸 전체 조회 실패", e);
            throw new LiveMediaException("SFU 룸 전체 조회 중 오류", e);
        }
    }

    /** 0(미설정)은 null 로 — 그대로 변환하면 1970 이라 유예를 항상 통과한다({@link #toInstant(long)} 과 동일 규칙). */
    private Instant toInstantFromSeconds(long seconds){
        if(seconds == 0){
            return null;
        }
        return Instant.ofEpochSecond(seconds);
    }

    @Override
    public String getSfuUrl(){
        return liveKitProperties.host();
    }

    /**
     * LiveKit 전체 ingress 목록 조회 — orphan live 정리 전용
     *
     * <p>정리 계열(deleteIngress 등)과 달리 실패를 삼키지 않고 던진다 — 빈 목록은 "고아 없음"으로
     * 읽혀 배치가 조용히 성공 종료하는 것을 막기 위함
     */
    @Override
    public List<IngressSummary> listAllIngress(){
        try{
            Response<List<IngressInfo>> response = ingressServiceClient.listIngress().execute();
            //실패판정
            if(!response.isSuccessful() || response.body() == null){
                log.error("LiveKit Ingress 전체 조회 실패: code={}, message={}", response.code(), response.message());
                throw new LiveMediaException("Ingress 전체 조회에 실패했습니다.");
            }
            //매핑해서 반환
            return response.body().stream()
                    .map(this::toSummary)
                    .toList();
        }catch (LiveMediaException e){
            throw e;
        }catch (Exception e){
            // IOException 만 잡으면 Retrofit·protobuf 가 던지는 RuntimeException 이 raw 로 새어나가
            // "인프라 예외는 어댑터에서 번역" 계약이 깨진다.
            log.error("LiveKit Ingress 전체 조회 실패", e);
            throw new LiveMediaException("Ingress 전체 조회 중 오류", e);
        }
    }

    /**
     * LiveKit 전체 egress 목록 조회 — 고아 미디어 정리와 오설정 가드 전용.
     *
     * <p>{@link #listAllIngress()} 와 같은 이유로 실패를 삼키지 않는다. null body 도 실패로 센다 —
     * 전역 스윕에서 빈 결과는 "클러스터 전체에 송출 없음"으로 읽히고, 그 오독은 후보 전량을 끊는다.
     * 방 단위인 {@link #listRoomEgress(UUID)} 도 같은 규칙이다.
     */
    @Override
    public List<EgressSummary> listAllEgress(){
        try{
            // 서버 측 activeOnly 필터를 쓰지 않는다 — 이 목록이 "활성 egress 없음 → 방송 강제 종료" 판정의
            // 입력이라, LiveKit 의 active 의미론(EGRESS_STARTING 포함 여부 등)이 우리 isStoppable 과 어긋나면
            // 정상 방송을 끊는다. 판정은 우리가 아는 상태값으로만 한다. 이력 누적이 문제가 되면 그때 검증 후 도입.
            Response<List<EgressInfo>> response = egressServiceClient.listEgress().execute();

            if(!response.isSuccessful() || response.body() == null){
                log.error("LiveKit Egress 전체 조회 실패: code={}, message={}", response.code(), response.message());
                throw new LiveMediaException("Egress 전체 조회에 실패했습니다.");
            }

            return response.body().stream()
                    .map(info -> new EgressSummary(
                            info.getEgressId(),
                            info.getRoomName(),
                            isStoppable(info.getStatus()),
                            toInstant(info.getStartedAt())
                    ))
                    .toList();

        }catch (LiveMediaException e){
            throw e;
        }catch (Exception e){
            // 위와 같은 이유 — IOException 밖의 실패도 도메인 예외로 번역한다.
            log.error("LiveKit Egress 전체 조회 실패", e);
            throw new LiveMediaException("Egress 전체 조회 중 오류", e);
        }
    }

    @Override
    public List<EgressSummary> listRoomEgress(UUID roomId) {
        try {
            Response<List<EgressInfo>> response = egressServiceClient.listEgress(roomId.toString()).execute();

            if (!response.isSuccessful()) {
                log.error("LiveKit 방별 Egress 조회 실패: roomId={}, code={}, message={}",
                        roomId, response.code(), response.message());
                throw new LiveMediaException("방별 Egress 조회에 실패했습니다.");
            }
            if (response.body() == null) {
                log.error("LiveKit 방별 Egress 조회 실패 — 성공 응답 본문 없음: roomId={}", roomId);
                throw new LiveMediaException("방별 Egress 조회 응답 본문이 없습니다.");
            }
            if (response.body().stream().anyMatch(info -> !roomId.toString().equals(info.getRoomName()))) {
                log.error("LiveKit 방별 Egress 조회 실패 — 다른 방 응답 포함: roomId={}", roomId);
                throw new LiveMediaException("방별 Egress 조회 응답에 다른 방이 포함됐습니다.");
            }

            return response.body().stream()
                    .map(info -> new EgressSummary(
                            info.getEgressId(),
                            info.getRoomName(),
                            isStoppable(info.getStatus()),
                            toInstant(info.getStartedAt())
                    ))
                    .toList();
        } catch (LiveMediaException e) {
            throw e;
        } catch (Exception e) {
            log.error("LiveKit 방별 Egress 조회 실패: roomId={}", roomId, e);
            throw new LiveMediaException("방별 Egress 조회 중 오류", e);
        }
    }

    private IngressSummary toSummary(IngressInfo info){
        return new IngressSummary(info.getIngressId(), info.getRoomName(), isPublishing(info), ingressCreatedAt(info));
    }

    /**
     * ingress 이름에 생성 시각(epoch ms)을 넣는다. LiveKit 의 {@code IngressInfo} 에는 생성 시각이 없고
     * ({@code state.startedAt} 은 송출 시작이다), 고아 정리는 "방금 만들어 아직 DB 에 안 실린 ingress" 를
     * 그 ingress 자기 나이로 가려야 한다 — 방의 {@code updated_at} 으로 재면 오래된 방에서 키를 재발급하는
     * 찰나에 새 ingress 가 고아로 보여 지워진다(SPR-208).
     */
    private String ingressName(UUID roomId){
        return INGRESS_NAME_PREFIX + roomId + "-" + timeProvider.now().toEpochMilli();
    }

    /** {@link #ingressName} 형식이 아니면(이 규칙 전에 만든 ingress 등) null — 생성 시각을 모른다. */
    private Instant ingressCreatedAt(IngressInfo info){
        String prefix = INGRESS_NAME_PREFIX + info.getRoomName() + "-";
        String name = info.getName();
        if (name == null || !name.startsWith(prefix)) {
            return null;
        }
        try {
            return Instant.ofEpochMilli(Long.parseLong(name.substring(prefix.length())));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * BUFFERING 도 송출로 본다 — OBS 가 순간 재접속하는 동안의 상태다. PUBLISHING 만 보면 그 찰나의 스냅샷
     * 하나가 "송출 안 함"이 되어 만료 배치의 파괴적 판단(ingress 삭제·SFU 방 닫기)에 그대로 들어간다.
     * 판정을 넓히는 방향은 fail-closed 다(살아 있다고 보고 손대지 않음).
     */
    private boolean isPublishing(IngressInfo info){
        if (!info.hasState()) {
            return false;
        }
        IngressState.Status status = info.getState().getStatus();
        return status == IngressState.Status.ENDPOINT_PUBLISHING
                || status == IngressState.Status.ENDPOINT_BUFFERING;
    }

    /**
     * LiveKit 의 unix 나노초를 Instant 로. 0(아직 시작 전)은 null 로 둔다 —
     * 그대로 변환하면 1970 이 되어 고아 판정 유예 시간을 항상 지난 것으로 만든다.
     */
    private Instant toInstant(long nanos){
        if(nanos == 0){
            return null;
        }
        return Instant.ofEpochSecond(0, nanos);
    }
}
