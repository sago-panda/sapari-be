package com.sapari.product.domain.model.product;

import java.util.UUID;

/**
 * 옵션값 표시용 프로젝션 — 옵션 타입 이름과 값.
 *
 * @param optionValueId 옵션값 id
 * @param typeName      옵션 타입 이름(예: 색상)
 * @param typeSortOrder 옵션 타입 정렬 순서. 표시 순서를 정한다
 * @param value         옵션값(예: 빨강)
 */
public record OptionValueLabel(UUID optionValueId, String typeName, int typeSortOrder, String value) {
}
