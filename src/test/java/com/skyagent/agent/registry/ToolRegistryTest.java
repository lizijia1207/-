package com.skyagent.agent.registry;

import com.skyagent.llm.dto.ToolDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 1.2.1 + 1.3.2 集成测试：验证真实 MyBatis 业务工具的自动扫描、Schema 生成、数据库查询与异常兜底。
 */
@SpringBootTest
@ActiveProfiles("test")
class ToolRegistryTest {

    @Autowired
    private ToolRegistry toolRegistry;

    @Test
    @SuppressWarnings("unchecked")
    void shouldAutoRegisterRealMyBatisToolsAndBuildSchema() {
        assertThat(toolRegistry.size()).isEqualTo(4);
        assertThat(toolRegistry.contains("query_dish")).isTrue();
        assertThat(toolRegistry.contains("search_dishes")).isTrue();
        assertThat(toolRegistry.contains("query_user_orders")).isTrue();
        assertThat(toolRegistry.contains("query_order_by_no")).isTrue();

        ToolDefinition searchDef = toolRegistry.getToolDefinitions().stream()
                .filter(d -> "search_dishes".equals(d.function().name()))
                .findFirst()
                .orElseThrow();

        Map<String, Object> params = searchDef.function().parameters();
        Map<String, Object> properties = (Map<String, Object>) params.get("properties");
        assertThat(properties).containsKeys("categoryName", "maxPrice", "spicy", "onlyAvailable");
        assertThat(((Map<String, Object>) properties.get("maxPrice")).get("type")).isEqualTo("number");
        assertThat(((Map<String, Object>) properties.get("onlyAvailable")).get("type")).isEqualTo("boolean");
        assertThat(params).doesNotContainKey("required");

        ToolDefinition orderDef = toolRegistry.getToolDefinitions().stream()
                .filter(d -> "query_user_orders".equals(d.function().name()))
                .findFirst()
                .orElseThrow();
        List<String> required = (List<String>) orderDef.function().parameters().get("required");
        assertThat(required).containsExactly("userId");
    }

    @Test
    void shouldExecuteRealDatabaseToolsSuccessfully() {
        // 1. 模糊查菜（MyBatis JOIN category）
        ToolExecutionOutcome dishOutcome = toolRegistry.execute("query_dish", "{\"dishName\":\"水煮鱼\"}");
        assertThat(dishOutcome.success()).isTrue();
        assertThat(dishOutcome.outputJson()).contains("68.00").contains("川湘热菜");

        // 2. 动态 SQL 筛选菜单（不辣 + 30 元以下 + 默认仅在售）
        ToolExecutionOutcome searchOutcome = toolRegistry.execute(
                "search_dishes",
                "{\"maxPrice\":30,\"spicy\":\"不辣\"}"
        );
        assertThat(searchOutcome.success()).isTrue();
        assertThat(searchOutcome.outputJson()).contains("清炒西兰花").contains("冰镇酸梅汤");
        // 番茄炒蛋 status=0 已售罄，默认不返回
        assertThat(searchOutcome.outputJson()).doesNotContain("番茄炒蛋");

        // 3. 查用户订单及明细
        ToolExecutionOutcome userOrderOutcome = toolRegistry.execute("query_user_orders", "{\"userId\":1001}");
        assertThat(userOrderOutcome.success()).isTrue();
        assertThat(userOrderOutcome.outputJson()).contains("SKY20261211001").contains("派送中").contains("水煮鱼 x1");

        // 4. 按订单号精确查询
        ToolExecutionOutcome orderByNoOutcome = toolRegistry.execute("query_order_by_no", "{\"orderNo\":\"SKY20261211002\"}");
        assertThat(orderByNoOutcome.success()).isTrue();
        assertThat(orderByNoOutcome.outputJson()).contains("待接单").contains("宫保鸡丁 x1");
    }

    @Test
    void shouldReturnSafeErrorJsonInsteadOfThrowingOnBadInput() {
        ToolExecutionOutcome unknown = toolRegistry.execute("not_exist_tool", "{}");
        assertThat(unknown.success()).isFalse();
        assertThat(unknown.outputJson()).contains("未找到");

        ToolExecutionOutcome missingParam = toolRegistry.execute("query_dish", "{}");
        assertThat(missingParam.success()).isFalse();
        assertThat(missingParam.outputJson()).contains("缺少必填参数");

        ToolExecutionOutcome invalidJson = toolRegistry.execute("query_dish", "{bad json");
        assertThat(invalidJson.success()).isFalse();
        assertThat(invalidJson.outputJson()).contains("JSON 解析失败");
    }
}
