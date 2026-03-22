package com.jasonzli.gameCore.minigames;

public enum MinigameType {
    HIDEANDSEEK("Hide & Seek"),
    TNTRUN("TNT Run"),
    SPLEEF("Spleef");

    private final String displayName;

    MinigameType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
