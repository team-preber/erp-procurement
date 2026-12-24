package com.preber.erpprocurement;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@EnablePostgresTestContainer
@EnableRedisTestContainer
class ErpProcurementApplicationTests {

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void contextLoads() {
    }

    @Test
    @DisplayName("공통 Jackson 자동 구성이 적용되어 일시를 서울 현지 시각과 오프셋으로 직렬화한다")
    void serializesInstantInSeoulOffset() {
        String json = jsonMapper.writeValueAsString(Instant.parse("2026-05-23T01:00:00Z"));

        assertThat(json).isEqualTo("\"2026-05-23T10:00:00+09:00\"");
    }
}
