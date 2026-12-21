package com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request;

import java.util.List;

public record ItemBatchRequest(List<Long> itemIds) {
}
