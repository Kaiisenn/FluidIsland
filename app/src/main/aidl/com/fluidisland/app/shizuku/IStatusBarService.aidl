package com.fluidisland.app.shizuku;

// Runs inside the Shizuku "user service" process (shell / root). Transaction ids are explicit because Shizuku
// reserves 16777114 for destroy().
interface IStatusBarService {
    void destroy() = 16777114;

    void hideStatusBar(boolean hideClock, boolean hideIcons) = 1;

    void restoreStatusBar() = 2;

    boolean isHidden() = 3;

    String exec(String command) = 4;
}
