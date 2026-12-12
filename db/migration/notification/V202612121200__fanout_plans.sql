-- 팬아웃 계획과 묶음 [SPR-249]
--
-- 계획 하나 = 이벤트 하나가 여러 명에게 가는 발송(라이브 3종 · 전원 대상 마케팅). 묶음 하나 = 그 계획의
-- user_id 구간 [from, to). 묶음은 명단을 저장하지 않는다 — 구성원은 펼치는 쪽이 발송 시점에 사본에서 정한다.

-- plan_id: 이벤트에서 온 계획은 봉투 eventId, 라이브 SOON·START 는 (종류, roomId, scheduledAt) 의 UUIDv5.
-- next_batch_no: 아직 만들지 않은 다음 묶음 번호. NULL 이면 묶음이 다 있다 — 미리 만든 계획은 NULL 로
-- 넣고, 나머지는 1 로 넣었다가 진행기가 열린 끝 묶음을 만들 때 NULL 로 바꾼다. NULL 인 계획에 묶음을
-- 더하면 열린 마지막 구간과 겹친다.
CREATE TABLE notification_schema.fanout_plans (
    plan_id       uuid        NOT NULL,
    lane          varchar(20) NOT NULL,
    type          varchar(35) NOT NULL,
    audience_ref  uuid,                                   -- roomId 등. uuid 인 이유는 notification_broadcasts 와 같다
    status        varchar(20) NOT NULL,
    deadline      timestamptz NOT NULL,
    payload       jsonb       NOT NULL,
    next_batch_no int,
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_fanout_plans PRIMARY KEY (plan_id),
    CONSTRAINT ck_fanout_plans_lane CHECK (lane IN ('FANOUT', 'CAMPAIGN')),
    CONSTRAINT ck_fanout_plans_status CHECK (status IN ('PREPARED', 'ACTIVE', 'DONE', 'CANCELLED'))
);
-- 진행기가 회차마다 진행할 계획을 찾는다.
CREATE INDEX ix_fanout_plans_active
    ON notification_schema.fanout_plans (deadline) WHERE status = 'ACTIVE';

-- 발송 게이트. from 은 구간 시작(첫 묶음은 가장 작은 uuid), to 가 NULL 이면 끝이 열린 마지막 묶음이다.
-- progress_user_id 는 펼치는 쪽이 처리를 마친 위치(NULL = 시작 전), attempt 는 진행기가 꺼낼 때마다
-- 올리는 값이고 펼치는 쪽 갱신의 조건(CAS)이다.
CREATE TABLE notification_schema.fanout_batches (
    plan_id          uuid        NOT NULL,
    batch_no         int         NOT NULL,
    from_user_id     uuid        NOT NULL,
    to_user_id       uuid,
    progress_user_id uuid,
    attempt          int         NOT NULL DEFAULT 0,
    status           varchar(20) NOT NULL,
    lease_until      timestamptz,
    dispatched_at    timestamptz,
    CONSTRAINT pk_fanout_batches PRIMARY KEY (plan_id, batch_no),
    CONSTRAINT fk_fanout_batches_plan FOREIGN KEY (plan_id)
        REFERENCES notification_schema.fanout_plans (plan_id) ON DELETE CASCADE,
    CONSTRAINT ck_fanout_batches_status CHECK (status IN ('PENDING', 'PUBLISHED', 'DISPATCHED'))
);
-- 진행기가 꺼낼 묶음(PENDING, 리스가 끝난 PUBLISHED)과 DONE 판정이 끝나지 않은 묶음만 본다.
CREATE INDEX ix_fanout_batches_open
    ON notification_schema.fanout_batches (plan_id, batch_no) WHERE status <> 'DISPATCHED';

-- 캠페인 계획의 대상(마케팅 동의자)을 user_id 순으로 나누고 센다. live_audiences 의 ix_live_audiences_active 와
-- 같은 일이다 — 없으면 경계 하나가 user_id 유니크 인덱스로 순서를 받으며 비동의자 힙까지 찍는다
-- (설정 30만 행 · 동의 10% 표본에서 12,040 vs 7 buffers).
CREATE INDEX ix_notification_settings_marketing
    ON notification_schema.notification_settings (user_id) WHERE marketing_consented_at IS NOT NULL;
