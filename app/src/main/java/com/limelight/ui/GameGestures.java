package com.limelight.ui;

import com.limelight.binding.input.GameInputDevice;

public interface GameGestures {
    void toggleKeyboard();

    default void showGameMenu(GameInputDevice device){};

    /** PC Cloud: advance the performance overlay to its next level (controller shortcut). */
    default void cyclePerfOverlay(){};

    /** PC Cloud: press the RivaTuner OSD hotkey (=) on the PC (controller shortcut). */
    default void toggleRivaTunerOsd(){};
}
