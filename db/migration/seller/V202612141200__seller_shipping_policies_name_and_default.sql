-- SPR-239: 배송비 정책 목록·생성 API (명세 21.1~21.2) 에 필요한 정책 이름과 기본 정책 표시.
-- 기존 행이 있을 수 있어 name 은 빈 문자열로 채운 뒤 기본값을 뗀다.

ALTER TABLE seller_schema.seller_shipping_policies
    ADD COLUMN name       varchar(50) NOT NULL DEFAULT '',
    ADD COLUMN is_default boolean     NOT NULL DEFAULT false;

ALTER TABLE seller_schema.seller_shipping_policies
    ALTER COLUMN name DROP DEFAULT;

-- 판매자당 기본 정책은 하나. 동시에 두 기본 정책을 저장하면 여기서 막힌다 (ShippingPolicyRepositoryImpl 이 409 로 바꾼다).
CREATE UNIQUE INDEX uk_seller_shipping_policies_default
    ON seller_schema.seller_shipping_policies (seller_id)
    WHERE is_default;

COMMENT ON COLUMN seller_schema.seller_shipping_policies.is_default IS '판매자 기본 정책. products.shipping_policy_id 가 NULL 이면 이 정책을 쓴다';
