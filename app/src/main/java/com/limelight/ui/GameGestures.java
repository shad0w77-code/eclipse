package com.limelight.ui;

import com.limelight.binding.input.GameInputDevice;

public interface GameGestures {
    void toggleKeyboard();

    default void showGameMenu(GameInputDevice device){};

    /** PC Cloud: advance the performance overlay to its next level (controller shortcut). */
    default void cyclePerfOverlay(){};

    /** Eclipse: send Alt+F4 to close the focused PC game (controller shortcut). */
    default void sendAltF4(){};
}
