package ai.demo.v2.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlatformInfoTest {

    @Test
    @DisplayName("current() 返回 v2 基线元信息")
    void currentReturnsBaselineMetadata() {
        PlatformInfo info = PlatformInfo.current();

        assertEquals("ai-demo-v2", info.name());
        assertEquals("1.0-SNAPSHOT", info.version());
        assertEquals("ai-demo-v2 1.0-SNAPSHOT", info.displayName());
    }
}
