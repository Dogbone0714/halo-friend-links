package io.github.dogbone0714.friendlinks;

import io.github.dogbone0714.friendlinks.extension.FriendLink;
import org.springframework.stereotype.Component;
import run.halo.app.extension.Scheme;
import run.halo.app.extension.SchemeManager;
import run.halo.app.plugin.BasePlugin;
import run.halo.app.plugin.PluginContext;

@Component
public class FriendLinksPlugin extends BasePlugin {

    private final SchemeManager schemeManager;

    public FriendLinksPlugin(PluginContext pluginContext, SchemeManager schemeManager) {
        super(pluginContext);
        this.schemeManager = schemeManager;
    }

    @Override
    public void start() {
        schemeManager.register(FriendLink.class);
    }

    @Override
    public void stop() {
        schemeManager.unregister(Scheme.buildFromType(FriendLink.class));
    }
}
