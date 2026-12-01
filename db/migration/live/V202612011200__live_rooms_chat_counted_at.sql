-- SPR-229 종료된 방의 채팅 수 확정.
-- chat_counted_at 이 NULL 이면 아직 세지 않은 방이다. chat_count 의 기본값 0 만으로는 "채팅 0건" 과 "아직 못 셈" 을
-- 가를 수 없어 둔다. 기존 종료 방도 NULL 로 시작하므로 확정 잡이 차례로 센다(메시지는 2년 보존).
ALTER TABLE live_schema.live_rooms ADD COLUMN chat_counted_at timestamptz;

-- 확정 잡의 후보 조회: WHERE status IN ('ENDED','CANCELLED') AND started_at IS NOT NULL AND chat_counted_at IS NULL
--                      AND ended_at < ? ORDER BY ended_at, id LIMIT ?
-- 부분 인덱스의 조건은 상수뿐이라 바인드 파라미터 쿼리에서도 증명된다. 확정된 방은 인덱스에서 빠지므로 작게 유지된다.
CREATE INDEX ON live_schema.live_rooms (ended_at, id) WHERE chat_counted_at IS NULL AND started_at IS NOT NULL;
