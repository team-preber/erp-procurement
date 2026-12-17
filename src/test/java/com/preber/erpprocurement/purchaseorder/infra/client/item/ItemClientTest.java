package com.preber.erpprocurement.purchaseorder.infra.client.item;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.preber.erpprocurement.support.JwtAuthentication.authenticateWithToken;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.request.ItemBatchRequest;
import com.preber.erpprocurement.purchaseorder.infra.client.item.dto.response.ItemResponse;
import com.preber.erpprocurement.support.FeignClientTest;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

@FeignClientTest
class ItemClientTest {

    @Autowired
    private ItemClient purchaseOrderItemClient;

    @Test
    @DisplayName("부품 id 목록을 본문으로 보내고 응답의 부품 정보를 읽는다")
    void postsItemIdsAsBody() {
        stubFor(post("/internal/v1/items/batch")
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer user-access-token"))
                .withRequestBody(equalToJson("""
                        {"itemIds": [214, 215]}
                        """))
                .willReturn(okJson("""
                        {"status": 200, "data": [
                          {"id": 214, "sku": "HMC-EN-00214", "name": "엔진오일 필터", "categoryPath": ["엔진"],
                           "barcode": null, "unit": "EA", "safetyQuantity": 80, "unitPrice": 8400, "active": true}
                        ]}
                        """)));
        authenticateWithToken("user-access-token");

        ErpResponse<List<ItemResponse>> response =
                purchaseOrderItemClient.getItems(new ItemBatchRequest(List.of(214L, 215L)));

        assertThat(response.getData()).containsExactly(
                new ItemResponse(214L, "HMC-EN-00214", "엔진오일 필터", "EA", 8_400L, true));
    }
}
