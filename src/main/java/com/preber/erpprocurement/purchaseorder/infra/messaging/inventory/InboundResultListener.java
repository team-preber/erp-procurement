package com.preber.erpprocurement.purchaseorder.infra.messaging.inventory;

import com.preber.erpcommon.inbox.InboxProcessor;
import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpprocurement.purchaseorder.application.saga.PurchaseOrderReceivingSaga;
import com.preber.erpprocurement.purchaseorder.infra.messaging.inventory.dto.InboundResultPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Inventory가 돌려준 입고 결과를 받아 입고 Saga를 마무리한다. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "erp.procurement.stock-saga.enabled", havingValue = "true")
public class InboundResultListener {

    static final String CONSUMER = "erp-procurement.receiving";
    static final String REPLY_TOPIC = "erp.procurement.replies";
    static final String INBOUND_COMPLETED = "InboundCompleted";
    static final String INBOUND_FAILED = "InboundFailed";

    private final InboxProcessor inbox;
    private final PurchaseOrderReceivingSaga receivingSaga;
    private final JsonMapper jsonMapper;

    // 결과마다 payload 모양이 다를 수 있으므로 종류를 확인한 뒤에 변환한다.
    @KafkaListener(topics = REPLY_TOPIC, groupId = CONSUMER)
    public void onResult(EventEnvelope<JsonNode> result) {
        switch (result.eventType()) {
            case INBOUND_COMPLETED -> inbox.process(CONSUMER, result,
                    () -> receivingSaga.complete(result.aggregateId(), result.correlationId()));
            case INBOUND_FAILED -> {
                InboundResultPayload payload = jsonMapper.treeToValue(result.payload(), InboundResultPayload.class);
                inbox.process(CONSUMER, result,
                        () -> receivingSaga.reject(result.aggregateId(), result.correlationId(), payload.reason()));
            }
            default -> log.warn("처리하지 않는 입고 결과입니다. eventType={}, eventId={}", result.eventType(), result.eventId());
        }
    }
}
