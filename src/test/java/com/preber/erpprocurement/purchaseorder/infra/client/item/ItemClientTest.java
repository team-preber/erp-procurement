package com.preber.erpprocurement.purchaseorder.infra.client.item;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpprocurement.purchaseorder.infra.client.StubServerClientTest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request.ItemBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemServiceResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ItemClientTest extends StubServerClientTest {

    @Autowired
    private ItemClient purchaseOrderItemClient;

    @Test
    @DisplayName("부품 id 목록을 본문으로 보내고 응답의 부품 정보를 읽는다")
    void postsItemIdsAsBody() {
        respond(200, """
                {"status": 200, "data": [
                  {"id": 214, "sku": "HMC-EN-00214", "name": "엔진오일 필터", "categoryPath": ["엔진"], "barcode": null,
                   "unit": "EA", "safetyQuantity": 80, "unitPrice": 8400, "active": true}
                ]}
                """);
        authenticateWithToken("user-access-token");

        ItemServiceResponse<List<ItemResponse>> response =
                purchaseOrderItemClient.getItems(new ItemBatchRequest(List.of(214L, 215L)));

        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestUri.get().getPath()).isEqualTo("/internal/v1/items/batch");
        assertThat(requestBody.get()).isEqualToIgnoringWhitespace("{\"itemIds\":[214,215]}");
        assertThat(authorization.get()).isEqualTo("Bearer user-access-token");
        assertThat(response.data()).containsExactly(
                new ItemResponse(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true));
    }
}
