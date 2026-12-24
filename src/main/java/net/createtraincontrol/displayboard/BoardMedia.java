package net.createtraincontrol.displayboard;

import java.net.URI;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Media policy for display boards without Create: Media Systems (images use built-in fetcher; video playback is disabled). */
public final class BoardMedia {
    private BoardMedia() { }

    /** Built-in still-image support is always available without external media mods. */
    public static boolean available() {
        return true;
    }

    /** External video streaming requires a standalone decoder and is disabled after CMS removal. */
    public static boolean videoAvailable() {
        return false;
    }

    public static DisplayBoardBlockEntity create(BlockPos pos, BlockState state) {
        return new DisplayBoardBlockEntity(pos, state);
    }

    public static boolean validAddress(String url) {
        if (url.length() > DisplayBoardBlockEntity.MAX_URL) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && uri.getUserInfo() == null
                && ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static boolean allowed(String url) {
        return validAddress(url);
    }
}
