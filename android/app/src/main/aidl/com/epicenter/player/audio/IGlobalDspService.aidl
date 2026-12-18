package com.epicenter.player.audio;

import android.os.Bundle;

interface IGlobalDspService {
    void setSettings(in Bundle settings) = 1;
    String start() = 2;
    void stop() = 3;
    boolean isRunning() = 4;
    String getStatus() = 5;
    void destroy() = 16777114;
}
