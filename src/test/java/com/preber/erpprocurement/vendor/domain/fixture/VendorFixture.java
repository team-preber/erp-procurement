package com.preber.erpprocurement.vendor.domain.fixture;

import com.preber.erpprocurement.vendor.domain.model.PaymentTerms;
import com.preber.erpprocurement.vendor.domain.model.Vendor;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 테스트용 공급사를 만든다.
 * DB에 저장할 공급사는 {@link #vendor}로, 저장하지 않는 단위 테스트용 공급사는 {@link #vendorWithId}로 만든다.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VendorFixture {

    public static Vendor vendor(String code) {
        return vendor(code, "한빛부품", "김담당");
    }

    public static Vendor vendor(String code, String name, String contactName) {
        return Vendor.builder()
                .code(code)
                .name(name)
                .contactName(contactName)
                .phone("02-0000-0000")
                .orderEmail("order@example.co.kr")
                .address("서울특별시 강남구")
                .paymentTerms(PaymentTerms.NET_30)
                .memo("납기 3일")
                .build();
    }

    public static Vendor vendorWithId(Long id, String code, String name) {
        Vendor vendor = vendor(code, name, "김담당");
        ReflectionTestUtils.setField(vendor, "id", id);
        return vendor;
    }
}
