package com.github.vanes430.zenlogin.limbo.protocol;

/**
 * Supported modern Minecraft protocol versions (1.21 through 26.4.1).
 */
public enum LimboProtocolVersion {
    MINECRAFT_1_21(767, "1.21"),
    MINECRAFT_1_21_2(768, "1.21.2"),
    MINECRAFT_1_21_4(769, "1.21.4"),
    MINECRAFT_1_21_5(770, "1.21.5"),
    MINECRAFT_1_21_6(771, "1.21.6"),
    MINECRAFT_1_21_7(772, "1.21.7"),
    MINECRAFT_1_21_9(773, "1.21.9"),
    MINECRAFT_1_21_11(774, "1.21.11"),
    MINECRAFT_26_1(775, "26.1"),
    MINECRAFT_26_2(776, "26.2"),
    MINECRAFT_26_3(777, "26.3"),
    MINECRAFT_26_4(778, "26.4"),
    MINECRAFT_26_4_1(779, "26.4.1");

    private final int protocolId;
    private final String versionName;

    LimboProtocolVersion(int protocolId, String versionName) {
        this.protocolId = protocolId;
        this.versionName = versionName;
    }

    public int getProtocolId() {
        return protocolId;
    }

    public String getVersionName() {
        return versionName;
    }

    public boolean atLeast(LimboProtocolVersion other) {
        return this.protocolId >= other.protocolId;
    }

    public static LimboProtocolVersion fromProtocolId(int id) {
        for (LimboProtocolVersion v : values()) {
            if (v.protocolId == id) {
                return v;
            }
        }
        return null;
    }
}
