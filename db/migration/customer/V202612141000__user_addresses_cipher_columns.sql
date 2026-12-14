-- 수령인·연락처·주소는 AES-GCM 암호문(<keyId>:<Base64>)으로 저장한다(AddressFieldCipher).
-- 암호문은 평문보다 길어 varchar(20) 같은 평문 기준 길이에 들어가지 않으므로 text 로 넓힌다.
-- 평문 길이 제한은 애플리케이션(CustomerAddress)이 검증한다.
ALTER TABLE customer_schema.user_addresses
    ALTER COLUMN recipient_name TYPE text,
    ALTER COLUMN phone TYPE text,
    ALTER COLUMN address TYPE text,
    ALTER COLUMN address_detail TYPE text;

-- 사용자당 기본 배송지는 최대 1개. 서비스의 사용자별 advisory lock 이 1차 방어이고 이 인덱스는 안전망이다.
CREATE UNIQUE INDEX ux_user_addresses_one_default
    ON customer_schema.user_addresses (user_id) WHERE is_default;
