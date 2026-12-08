-- 알림함 V2 [SPR-234]
--
-- notifications 를 created_at 월 범위 파티션 테이블로 다시 만든다. 일반 테이블을 파티션 테이블로 바꾸는
-- ALTER 는 없어서, 지우고 새로 만든다. V1 의 notifications 는 쓰는 코드가 없어 비어 있어야 한다 —
-- 행이 하나라도 있으면 아래 가드가 이 마이그레이션을 멈춘다(조용히 지우지 않는다).
--
-- DEFAULT 파티션은 두지 않는다. 범위 밖 행이 DEFAULT 에 하나라도 들어가면 그 범위의 파티션 생성이
-- 실패해 생성 잡이 멈추고, 복구는 수작업이다. 파티션이 없는 달의 INSERT 는 그대로 실패한다.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM notification_schema.notifications) THEN
        RAISE EXCEPTION 'notification_schema.notifications 에 행이 있다 — 파티션 테이블로 다시 만들면 지워진다. 옮길 방법을 먼저 정할 것';
    END IF;
END $$;

DROP TABLE notification_schema.notifications;

-- 개인 알림. 파티션 키 created_at(이벤트 시각). inserted_at 은 이 행을 쓴 트랜잭션의 시작 시각이고
-- 읽음 판정("전체 읽음" 워터마크와 비교)에 쓴다 — 늦게 들어온 행을 워터마크가 삼키지 않게.
CREATE TABLE notification_schema.notifications (
    id              uuid         NOT NULL DEFAULT gen_random_uuid(),
    user_id         uuid         NOT NULL,                -- ref: user_schema.users.id
    source_event_id uuid         NOT NULL,
    type            varchar(35)  NOT NULL,
    title           varchar(255) NOT NULL,
    message         text         NOT NULL,
    reference_id    uuid,
    reference_type  varchar(50),
    is_read         boolean      NOT NULL DEFAULT false,
    sent_at         timestamptz,
    created_at      timestamptz  NOT NULL,
    inserted_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_notifications PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
-- 같은 이벤트가 같은 사용자에게 다시 와도(재배달) 한 행. 파티션 테이블의 유니크는 파티션 키를 포함해야 만들어진다.
CREATE UNIQUE INDEX uq_notifications_source_event
    ON notification_schema.notifications (source_event_id, user_id, type, created_at);
-- 알림함 한 페이지: (created_at, id) 커서로 정렬 없이 읽는다.
CREATE INDEX ix_notifications_inbox_cursor
    ON notification_schema.notifications (user_id, created_at DESC, id DESC);
-- 안 읽은 수: inserted_at 을 인덱스에 실어 힙을 읽지 않는다(Index Only Scan). V1 의 같은 열 인덱스를 대신한다.
CREATE INDEX ix_notifications_unread
    ON notification_schema.notifications (user_id, is_read, created_at) INCLUDE (inserted_at);

-- 여러 사람이 같이 보는 알림(라이브 시작·전원 대상 마케팅). 수신자마다 행을 만들지 않고 한 행만 쓰고,
-- 누가 보는지는 audience_kind·audience_ref 가 정한다(라이브는 live_audiences). 개인 행과 같은 이유로
-- inserted_at 을 둔다 — 앱이 값을 넣지 않는다.
CREATE TABLE notification_schema.notification_broadcasts (
    id              uuid         NOT NULL DEFAULT gen_random_uuid(),
    source_event_id uuid         NOT NULL,
    type            varchar(35)  NOT NULL,
    audience_kind   varchar(20)  NOT NULL,                -- LIVE_ROOM | ALL_MARKETING
    audience_ref    uuid,                                 -- LIVE_ROOM 이면 roomId. uuid 인 이유는 뱃지 조인 주석
    title           varchar(255) NOT NULL,
    message         text         NOT NULL,
    reference_id    uuid,
    reference_type  varchar(50),
    created_at      timestamptz  NOT NULL,
    inserted_at     timestamptz  NOT NULL DEFAULT now(),
    audience_until  timestamptz,                          -- 노출 기준(= 발송 계획 마감)
    revoked_at      timestamptz,                          -- 재예약으로 무효가 된 행
    CONSTRAINT pk_notification_broadcasts PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE UNIQUE INDEX uq_notification_broadcasts_source_event
    ON notification_schema.notification_broadcasts (source_event_id, created_at);
-- 알림함: 내가 구독한 방마다 읽는다.
CREATE INDEX ix_notification_broadcasts_audience
    ON notification_schema.notification_broadcasts (audience_kind, audience_ref, created_at DESC);
-- 뱃지: 최근 7일 창의 행에서 출발해 내 방 목록(live_audiences.room_id, uuid)과 맞춘다 — 창 부분을 힙 없이
-- 읽는다. audience_ref 가 문자열이면 조인마다 캐스트가 필요하고, 캐스트를 room_id 쪽에 걸면 플래너의 출발이
-- 내 방 쪽으로 뒤집혀 비용이 내 방 수에 묶인다. 그래서 같은 타입(uuid)으로 둔다.
CREATE INDEX ix_notification_broadcasts_window
    ON notification_schema.notification_broadcasts (audience_kind, created_at DESC)
    INCLUDE (audience_ref, audience_until, revoked_at, inserted_at);

-- 월 파티션을 이번 달(UTC)부터 months_ahead 달 뒤까지 만든다. 이미 있는 것은 건너뛰고, 만든 수를 돌려준다.
-- notification-app 의 생성 잡이 같은 함수를 부른다 — 이름·경계 규칙이 한 자리에 있게.
-- 경계는 UTC 월이다. KST 세션의 \d+ 나 INSERT 실패 메시지에는 '2026-12-01 09:00:00+09' 처럼 세션 TZ 로
-- 표시될 뿐 같은 순간이다.
-- 지난달은 만들지 않는다 — 그 달이 이번 달일 때 이미 만들어졌다. 없는 과거는 이 마이그레이션이 돈 달보다
-- 앞의 달뿐이고, 그 달의 늦은 이벤트는 INSERT 가 실패한다.
-- 여러 인스턴스가 동시에 불러도 트랜잭션 advisory lock 이 한 번에 하나만 들인다. 1-인자(bigint) 형태라
-- 2-인자 형태로 잡는 다른 잠금(스케줄러 리더 잠금 등)과 키 공간이 겹치지 않는다.
CREATE FUNCTION notification_schema.ensure_monthly_partitions(months_ahead int)
    RETURNS int
    LANGUAGE plpgsql
AS $$
DECLARE
    month_start timestamp;
    parent      text;
    partition   text;
    created     int := 0;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtext('notification_schema.ensure_monthly_partitions'));
    FOR i IN 0..months_ahead LOOP
        month_start := date_trunc('month', now() AT TIME ZONE 'UTC') + make_interval(months => i);
        FOREACH parent IN ARRAY ARRAY['notifications', 'notification_broadcasts'] LOOP
            partition := parent || '_' || to_char(month_start, 'YYYYMM');
            IF to_regclass(format('notification_schema.%I', partition)) IS NULL THEN
                EXECUTE format(
                    'CREATE TABLE notification_schema.%I PARTITION OF notification_schema.%I FOR VALUES FROM (%L) TO (%L)',
                    partition, parent,
                    month_start AT TIME ZONE 'UTC',
                    (month_start + interval '1 month') AT TIME ZONE 'UTC');
                created := created + 1;
            END IF;
        END LOOP;
    END LOOP;
    RETURN created;
END $$;

SELECT notification_schema.ensure_monthly_partitions(3);

-- 발송 이력은 개인 알림 또는 브로드캐스트 중 정확히 하나에 붙는다. 브로드캐스트에는 개인 행이 없다.
ALTER TABLE notification_schema.push_notification_logs
    ALTER COLUMN notification_id DROP NOT NULL,
    ADD COLUMN broadcast_id uuid,
    ADD CONSTRAINT ck_push_notification_logs_one_target
        CHECK ((notification_id IS NULL) <> (broadcast_id IS NULL));
CREATE INDEX ON notification_schema.push_notification_logs (broadcast_id);

-- 라이브 구독 사본(live 이벤트로 채운다 — 채우는 쪽은 다음 티켓). 브로드캐스트를 누가 보는지를 이 행이
-- 정하므로 알림함의 일부다. 구독을 끊어도 행을 지우지 않고 묘비(unsubscribed_at)를 남긴다 — 지우면 비교할
-- version 이 없어 재배달된 구독 이벤트가 끊은 사람을 되살린다. version 은 들어온 값이 더 클 때만 반영한다.
CREATE TABLE notification_schema.live_audiences (
    room_id         uuid        NOT NULL,
    user_id         uuid        NOT NULL,
    subscribed_at   timestamptz NOT NULL,
    unsubscribed_at timestamptz,
    version         bigint      NOT NULL,
    CONSTRAINT pk_live_audiences PRIMARY KEY (room_id, user_id)
);
-- 발송 명단을 user_id 구간으로 나눠 읽을 때 묘비를 인덱스 단계에서 거른다.
CREATE INDEX ix_live_audiences_active
    ON notification_schema.live_audiences (room_id, user_id) WHERE unsubscribed_at IS NULL;
-- 알림함: 내가 구독한 적 있는 방. 묘비도 포함해야 한다 — 끊기 전에 생긴 브로드캐스트는 계속 보인다.
CREATE INDEX ix_live_audiences_user
    ON notification_schema.live_audiences (user_id, subscribed_at DESC) INCLUDE (room_id, unsubscribed_at);

-- 브로드캐스트를 하나씩 읽었을 때만 쓴다.
CREATE TABLE notification_schema.broadcast_reads (
    user_id      uuid        NOT NULL,
    broadcast_id uuid        NOT NULL,
    read_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_broadcast_reads PRIMARY KEY (user_id, broadcast_id)
);

-- "전체 읽음" 이 남기는 워터마크 둘. 개인 행의 is_read 는 하나씩 읽었을 때만 쓴다 — 전체 읽음이 파티션
-- 전부에 걸친 큰 UPDATE 가 되지 않게. 안 읽음 판정은 inserted_at 과 비교한다(created_at 이 아니다).
CREATE TABLE notification_schema.inbox_read_marks (
    user_id                 uuid        NOT NULL,
    personal_read_through   timestamptz,
    broadcasts_read_through timestamptz,
    updated_at              timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_inbox_read_marks PRIMARY KEY (user_id)
);

-- 광고성 정보 수신 동의 시각. 정보통신망법 시행령 제62조의3: 수신동의를 받은 날부터 2년마다 동의 여부를
-- 확인해야 한다. 그 기산일이고, 마케팅 브로드캐스트 노출도 이 시각에 동의 상태였는지로 가른다.
ALTER TABLE notification_schema.notification_settings
    ADD COLUMN marketing_consented_at timestamptz;
