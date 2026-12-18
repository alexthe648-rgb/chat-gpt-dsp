package com.epicenter.player.audio;

import android.os.Bundle;

interface IGlobalDspService {
    void setSettings(in Bundle settings);
    String start();
    void stop();
    boolean isRunning();
    String getStatus();
    void destroy() = 16777114;
}
