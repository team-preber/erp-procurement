package com.preber.erpprocurement.vendor.domain.model;

/** 공급사 거래 조건. 화면 라벨: NET_30 월말 결제, NET_45 익월 15일, PREPAID 선결제. 미설정은 null. */
public enum PaymentTerms {
    NET_30,
    NET_45,
    PREPAID
}
