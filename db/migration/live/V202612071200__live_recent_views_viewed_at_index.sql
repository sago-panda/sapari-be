-- SPR-208 최근 본 라이브 보존 기한: 90일 지난 행을 매일 지운다(PurgeRecentViewsService).
-- 기존 인덱스는 user_id 가 앞이라 "viewed_at < ?" 로 지울 행을 찾지 못하고 매 묶음 전체를 훑는다.
CREATE INDEX ON live_schema.live_recent_views (viewed_at);
