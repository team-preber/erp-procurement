package com.preber.erpprocurement.vendor.api.dto.request;

import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Set;

@Schema(description = "공급사 수정 요청 (코드와 활성 여부는 수정 불가, 담당 분류는 전체 교체)")
public record VendorUpdateRequest(
        @Schema(description = "공급사명 (앞뒤 공백 제거 후 1~50자)", example = "동방전장")
        @NotBlank(message = "공급사명을 입력해 주세요.")
        @Size(max = 50, message = "공급사명은 50자 이하여야 합니다.")
        String name,

        @Schema(description = "담당 대분류 ID 목록 (대분류 1개 이상, 양수, 중복은 하나로 처리, 전체 교체)", example = "[20, 30]")
        @NotEmpty(message = "담당 분류를 하나 이상 선택해 주세요.")
        Set<@NotNull(message = "분류 ID를 입력해 주세요.") @Positive(message = "분류 ID는 양수여야 합니다.") Long> categoryIds,

        @Schema(description = "담당자명 (앞뒤 공백 제거 후 1~20자)", example = "김담당")
        @NotBlank(message = "담당자명을 입력해 주세요.")
        @Size(max = 20, message = "담당자명은 20자 이하여야 합니다.")
        String contactName,

        @Schema(description = "연락처 (숫자와 하이픈만, 숫자 1개 이상, 30자 이하)", example = "02-0000-0000")
        @NotBlank(message = "연락처를 입력해 주세요.")
        @Size(max = 30, message = "연락처는 30자 이하여야 합니다.")
        @Pattern(regexp = PHONE_PATTERN, message = "연락처는 숫자와 하이픈만 입력할 수 있습니다.")
        String phone,

        @Schema(description = "발주 수신 이메일 (빈 문자열이면 null, 생략하면 null로 초기화)", example = "order@example.co.kr", nullable = true)
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
        String orderEmail,

        @Schema(description = "거래 조건 (NET_30: 월말 결제, NET_45: 익월 15일, PREPAID: 선결제, 미설정은 null, 빈 문자열은 400)", example = "NET_30", nullable = true)
        PaymentTerms paymentTerms,

        @Schema(description = "메모 (300자 이하, 빈 문자열이면 null, 생략하면 null로 초기화)", example = "납기 3일", nullable = true)
        @Size(max = 300, message = "메모는 300자 이하여야 합니다.")
        String memo,

        @Schema(description = "주소 (255자 이하, 생략 또는 빈 문자열이면 null로 초기화)", example = "서울특별시 강남구", nullable = true)
        @Size(max = 255, message = "주소는 255자 이하여야 합니다.")
        String address
) {

    // 숫자와 하이픈만 허용하고 숫자가 하나 이상 있어야 한다.
    private static final String PHONE_PATTERN = "^(?=.*[0-9])[0-9-]+$";

    // 공급사명과 담당자명은 앞뒤 공백을 지운 값으로 검증하고 저장한다.
    // 선택 필드는 빈 문자열이나 공백만 있으면 값이 없는 것으로 보고 검증 전에 null로 바꾼다.
    public VendorUpdateRequest {
        name = name == null ? null : name.strip();
        contactName = contactName == null ? null : contactName.strip();
        orderEmail = blankToNull(orderEmail);
        memo = blankToNull(memo);
        address = blankToNull(address);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
