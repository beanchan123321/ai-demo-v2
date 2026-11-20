package ai.demo.v2.core;

/**
 * 平台元信息，供启动日志与 /actuator/info 复用。
 * 作为 v2 首块可编译、可测试的代码，用来验证 JUnit + JaCoCo 门禁链路通路。
 */
public record PlatformInfo(String name, String version) {

    public static PlatformInfo current() {
        return new PlatformInfo("ai-demo-v2", "1.0-SNAPSHOT");
    }

    public String displayName() {
        return name + " " + version;
    }
}
