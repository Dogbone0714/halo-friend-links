package io.github.dogbone0714.friendlinks.mcp;

import io.github.dogbone0714.friendlinks.service.FriendLinkAdminService;
import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import io.github.dogbone0714.friendlinks.service.GraphService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 只有安裝了 Halo 官方 MCP Server 外掛時才註冊工具。條件必須用字串形式的類別名稱，
 * 因為沒安裝時執行環境中不存在該 API。
 */
@Configuration
@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")
public class McpToolConfiguration {

    @Bean
    FriendLinkMcpToolProvider friendLinkMcpToolProvider(FriendLinkService friendLinkService,
        FriendLinkAdminService adminService, GraphService graphService) {
        return new FriendLinkMcpToolProvider(friendLinkService, adminService, graphService);
    }
}
