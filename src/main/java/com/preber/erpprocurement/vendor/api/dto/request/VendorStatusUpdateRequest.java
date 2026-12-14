package com.preber.erpprocurement.vendor.api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "공급사 활성 상태 변경 요청")
public record VendorStatusUpdateRequest(
        @Schema(description = "활성 여부 (false: 거래 중단, true: 거래 재개)", example = "false")
        @NotNull(message = "활성 여부를 입력해 주세요.")
        Boolean active
) {
}
