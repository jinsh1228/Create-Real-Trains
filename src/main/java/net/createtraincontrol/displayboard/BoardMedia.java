package net.createtraincontrol.displayboard;

import java.net.URI;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Address syntax shared by the clipboard, saved displays and train ads. Only clients fetch media. */
public final class BoardMedia {
    private BoardMedia() { }

    /** Built-in still-image support is always available without external media mods. */
    public static boolean available() {
        return true;
    }

    public static DisplayBoardBlockEntity create(BlockPos pos, BlockState state) {
        return new DisplayBoardBlockEntity(pos, state);
    }

    public static boolean validAddress(String url) {
        if (url == null || url.length() > DisplayBoardBlockEntity.MAX_URL) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            if ("crt".equals(uri.getScheme())) {
                return "media".equals(uri.getRawAuthority()) && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && uri.getRawPath().matches("/[a-z0-9_./-]{1,240}")
                    && !uri.getRawPath().contains("..") && !uri.getRawPath().contains("//")
                    && !uri.getRawPath().contains("/./") && !uri.getRawPath().endsWith("/");
            }
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getRawFragment() == null
                && uri.getPort() != 0 && uri.getPort() <= 65535
                && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static boolean allowed(String url) {
        return validAddress(url);
    }
}
