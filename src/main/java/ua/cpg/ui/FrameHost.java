package ua.cpg.ui;

import java.nio.file.Path;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import ua.cpg.Platform;

/** Which screens {@link ScreenFrame} can resize. */
final class FrameHost {
    private FrameHost() {
    }

    static boolean owns(Screen screen) {
        return screen.getClass().getPackageName().equals("ua.cpg");
    }

    /** The size of a box in the middle that is all there is to a screen, or null if the screen uses all its room. */
    static int @Nullable [] panel(Screen screen) {
        return null;
    }

    /** What the size of such a box is saved under. */
    static String name(Screen screen) {
        return "";
    }

    static Path file() {
        return Platform.configDir().resolve("cpg-windows.properties");
    }
}
