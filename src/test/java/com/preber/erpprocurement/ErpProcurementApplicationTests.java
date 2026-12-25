package com.preber.erpprocurement;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import com.preber.erpprocurement.purchaseorder.application.saga.PurchaseOrderReceivingSaga;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderReceiptService;
import com.preber.erpprocurement.purchaseorder.application.service.PurchaseOrderReceiving;
import com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.InboundResultListener;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class ErpProcurementApplicationTests {

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private ApplicationContext context;

    @Test
    void contextLoads() {
    }

    @Test
    @DisplayName("입고는 기본값이 API 호출 방식이고 Kafka로 주고받는 빈을 만들지 않는다")
    void usesInventoryApiForReceivingByDefault() {
        assertThat(context.getBean(PurchaseOrderReceiving.class)).isInstanceOf(PurchaseOrderReceiptService.class);
        assertThat(context.getBeansOfType(PurchaseOrderReceivingSaga.class)).isEmpty();
        assertThat(context.getBeansOfType(InboundResultListener.class)).isEmpty();
        assertThat(context.getEnvironment().getProperty("erp.inbox.cleanup.enabled", Boolean.class)).isFalse();
    }

    @Test
    @DisplayName("공통 Jackson 자동 구성이 적용되어 일시를 서울 현지 시각과 오프셋으로 직렬화한다")
    void serializesInstantInSeoulOffset() {
        String json = jsonMapper.writeValueAsString(Instant.parse("2026-05-23T01:00:00Z"));

        assertThat(json).isEqualTo("\"2026-05-23T10:00:00+09:00\"");
    }
}
