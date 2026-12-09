package dev.bakaru.affixoptimizer.pob;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Settings under {@code pob.*}.
 *
 * @param mode           {@code process} runs real PathOfBuilding-PoE2 with LuaJIT; {@code fake} uses
 *                       {@link FakePobBridge} (no Lua needed, numbers are made up)
 * @param home           the PathOfBuilding-PoE2 checkout (the folder that has {@code src/HeadlessWrapper.lua})
 * @param luajit         LuaJIT command; it must support PoB2's {@code +=} syntax (LuaJIT from July 2026 or newer)
 * @param bridgeScript   path to {@code pob-bridge/bridge.lua}
 * @param luaCpath       extra entries for LUA_CPATH, where the {@code lua-utf8} native module is
 * @param workers        LuaJIT processes that calculate in parallel
 * @param startupTimeout how long one process may take to start PoB
 * @param callTimeout    how long one request (load or evaluate) may take
 */
@ConfigurationProperties("pob")
public record PobProperties(
        @DefaultValue("process") Mode mode,
        @DefaultValue(".pob/PathOfBuilding-PoE2") String home,
        @DefaultValue(".pob/bin/luajit") String luajit,
        @DefaultValue("pob-bridge/bridge.lua") String bridgeScript,
        @DefaultValue(".pob/lib/?.so") String luaCpath,
        @DefaultValue("2") int workers,
        @DefaultValue("120s") Duration startupTimeout,
        @DefaultValue("60s") Duration callTimeout) {

    public enum Mode {
        PROCESS,
        FAKE
    }
}
