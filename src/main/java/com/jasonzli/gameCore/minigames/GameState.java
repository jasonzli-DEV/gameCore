package com.jasonzli.gameCore.minigames;

public enum GameState {
    IDLE,        // No game running, no queue
    COUNTDOWN,   // Queue countdown running (15 seconds)
    STARTING,    // Players accepted, teleporting & setting up
    IN_GAME,     // Active game
    ENDING       // Win condition met, 5-second hold before returning to lobby
}
