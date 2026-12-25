package io.github.dogbone0714.friendlinks.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import io.github.dogbone0714.friendlinks.extension.FriendLink.BacklinkState;
import io.github.dogbone0714.friendlinks.extension.FriendLink.State;
import io.github.dogbone0714.friendlinks.service.FriendLinkAdminService;
import io.github.dogbone0714.friendlinks.service.FriendLinkService;
import io.github.dogbone0714.friendlinks.service.GraphService;
import io.github.dogbone0714.friendlinks.service.SettingsService;
import io.github.dogbone0714.friendlinks.vo.GraphVo;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolResult;

class FriendLinkMcpToolProviderTest {

    private final ReactiveExtensionClient client = mock(ReactiveExtensionClient.class);
    private final FriendLinkService service = mock(FriendLinkService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final GraphService graph = mock(GraphService.class);
    private final FriendLinkMcpToolProvider provider = new FriendLinkMcpToolProvider(service,
        new FriendLinkAdminService(client, service, settings), graph, Duration.ofMillis(100));

    private FriendLink alice;
    private FriendLink bob;

    @BeforeEach
    void setUp() {
        alice = link("alice", "https://alice.dev", State.APPROVED, BacklinkState.FOUND);
        alice.getSpec().setEmail("a@alice.dev");
        alice.getSpec().setMessage("hello there");
        alice.getSpec().setGroup("技術");
        bob = link("bob", "https://bob.dev", State.PENDING, BacklinkState.MISSING);
        when(service.listAll()).thenReturn(Flux.just(alice, bob));
        when(settings.siteInfo()).thenReturn(Mono.just(new SettingsService.SiteInfo(
            "Me", "https://me.dev", null, null, List.of("me.dev"))));
        when(client.fetch(eq(FriendLink.class), anyString())).thenReturn(Mono.empty());
        when(client.fetch(FriendLink.class, "alice")).thenReturn(Mono.just(alice));
        when(client.fetch(FriendLink.class, "bob")).thenReturn(Mono.just(bob));
        when(client.create(any(FriendLink.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(client.update(any(FriendLink.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
    }

    @Test
    void exposesExactlyTheAgreedToolsWithoutDelete() {
        assertThat(provider.tools().map(McpToolDefinition::name).collectList().block())
            .containsExactly("list_friend_links", "get_friend_link", "create_friend_link",
                "update_friend_link", "review_friend_link", "check_backlink",
                "get_universe_stats");
    }

    @Test
    void listFiltersPagesAndHidesPrivateFields() {
        var all = call("list_friend_links", Map.of());
        assertThat(all.structuredContent()).containsEntry("total", 2);
        assertThat(all.structuredContent().toString())
            .doesNotContain("a@alice.dev").doesNotContain("hello there");

        assertThat(names(call("list_friend_links", Map.of("state", "PENDING"))))
            .containsExactly("bob");
        assertThat(names(call("list_friend_links", Map.of("backlink", "FOUND"))))
            .containsExactly("alice");
        assertThat(names(call("list_friend_links", Map.of("keyword", "BOB.dev"))))
            .containsExactly("bob");
        var page = call("list_friend_links", Map.of("offset", 1, "limit", 1));
        assertThat(names(page)).containsExactly("bob");
        assertThat(page.structuredContent()).containsEntry("total", 2);
    }

    @Test
    void getReturnsDetailOrNotFound() {
        assertThat(friend(call("get_friend_link", Map.of("name", "alice"))))
            .containsEntry("email", "a@alice.dev")
            .containsEntry("submissionMessage", "hello there");
        assertError(call("get_friend_link", Map.of("name", "nobody")), "NOT_FOUND");
    }

    @Test
    void createDefaultsToApproved() {
        var result = call("create_friend_link",
            Map.of("displayName", " Carol ", "url", "https://carol.dev", "logo", "/upload/c.png"));
        assertThat(result.error()).isFalse();
        assertThat(friend(result)).containsEntry("displayName", "Carol")
            .containsEntry("state", "APPROVED").containsEntry("source", "ADMIN");
    }

    @Test
    void createRejectsDuplicateSelfAndInvalidUrls() {
        assertError(call("create_friend_link",
            Map.of("displayName", "A", "url", "https://www.alice.dev/blog")), "CONFLICT");
        assertError(call("create_friend_link",
            Map.of("displayName", "Me", "url", "https://me.dev")), "INVALID_ARGUMENT");
        assertError(call("create_friend_link",
            Map.of("displayName", "X", "url", "javascript:alert(1)")), "INVALID_ARGUMENT");
        assertError(call("create_friend_link", Map.of("displayName", "X",
            "url", "https://x.dev", "linkPageUrl", "https://evil.dev/links")), "INVALID_ARGUMENT");
        assertError(call("create_friend_link", Map.of("displayName", "X",
            "url", "https://x.dev", "logo", "//evil.dev/x.png")), "INVALID_ARGUMENT");
        verify(client, never()).create(any());
    }

    @Test
    void updateChangesOnlySuppliedFieldsAndClearsWithEmptyString() {
        alice.getSpec().setLogo("legacy.png");
        var updated = friend(call("update_friend_link",
            Map.of("name", "alice", "description", "new", "group", "", "priority", 3)));
        assertThat(updated).containsEntry("description", "new").containsEntry("priority", 3)
            .containsEntry("displayName", "alice").containsEntry("email", "a@alice.dev")
            .containsEntry("logo", "legacy.png").doesNotContainKey("group");
    }

    @Test
    void updateRejectsBadChanges() {
        assertError(call("update_friend_link", Map.of("name", "alice")), "INVALID_ARGUMENT");
        assertError(call("update_friend_link", Map.of("name", "alice", "displayName", "")),
            "INVALID_ARGUMENT");
        assertError(call("update_friend_link", Map.of("name", "bob", "url", "https://alice.dev")),
            "CONFLICT");
        verify(client, never()).update(any());
    }

    @Test
    void reviewRetriesOnVersionConflict() {
        when(client.update(any(FriendLink.class)))
            .thenReturn(Mono.error(new OptimisticLockingFailureException("stale")))
            .thenAnswer(i -> Mono.just(i.getArgument(0)));
        assertThat(friend(call("review_friend_link", Map.of("name", "bob", "state", "REJECTED"))))
            .containsEntry("state", "REJECTED");
        verify(client, times(2)).update(any());
    }

    @Test
    void checkReturnsResultAndReportsNotFound() {
        when(service.check("alice")).thenReturn(Mono.just(alice));
        assertThat(call("check_backlink", Map.of("name", "alice")).structuredContent())
            .containsEntry("completed", true);
        assertError(call("check_backlink", Map.of("name", "nobody")), "NOT_FOUND");
    }

    @Test
    void slowCheckKeepsRunningAfterReply() throws Exception {
        var finished = new AtomicBoolean();
        when(service.check("alice")).thenReturn(Mono.delay(Duration.ofMillis(400))
            .map(x -> alice).doOnNext(x -> finished.set(true)));
        assertThat(call("check_backlink", Map.of("name", "alice")).structuredContent())
            .containsEntry("completed", false);
        assertThat(finished).isFalse();
        Thread.sleep(800);
        assertThat(finished).isTrue();
    }

    @Test
    void statsCountStates() {
        when(graph.build()).thenReturn(Mono.just(new GraphVo(null, List.of(), List.of(),
            new GraphVo.Stats(1, 1, 0, 0, 0, 0, 0))));
        var content = call("get_universe_stats", Map.of()).structuredContent();
        assertThat(content).containsEntry("total", 2)
            .containsEntry("states", Map.of("PENDING", 1L, "APPROVED", 1L, "REJECTED", 0L));
    }

    private McpToolResult call(String tool, Map<String, Object> args) {
        return provider.tools().filter(t -> t.name().equals(tool)).single()
            .flatMap(t -> t.handler().execute(new McpToolInvocation(tool, args)))
            .block(Duration.ofSeconds(10));
    }

    private static void assertError(McpToolResult result, String code) {
        assertThat(result.error()).isTrue();
        assertThat(result.textContent()).startsWith(code + ":");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> friend(McpToolResult result) {
        assertThat(result.error()).as(result.textContent()).isFalse();
        return (Map<String, Object>) result.structuredContent().get("friendLink");
    }

    @SuppressWarnings("unchecked")
    private static List<Object> names(McpToolResult result) {
        return ((List<Map<String, Object>>) result.structuredContent().get("items")).stream()
            .map(m -> m.get("name")).toList();
    }

    private static FriendLink link(String name, String url, State state, BacklinkState backlink) {
        var link = new FriendLink();
        var metadata = new Metadata();
        metadata.setName(name);
        link.setMetadata(metadata);
        link.getSpec().setDisplayName(name);
        link.getSpec().setUrl(url);
        link.getSpec().setState(state);
        link.getStatus().setBacklink(backlink);
        return link;
    }
}
