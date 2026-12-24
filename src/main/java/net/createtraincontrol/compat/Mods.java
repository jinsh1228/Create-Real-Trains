package net.createtraincontrol.compat;

import net.neoforged.fml.ModList;

/**
 * The optional mods this mod works with. Create and Create: Electro Energetics are the only ones it needs. Classes that name another
 * mod's types are loaded only behind these flags: the rail dispatch desktop apps and Navigator's readers, and {@code compat.media}.
 */
public final class Mods {
    /** Create Railways Navigator: lines, categories, station tags and predicted departures. */
    public static final boolean NAVIGATOR = loaded("createrailwaysnavigator");
    /** Create Diesel Generators: the sound of the underfloor diesel engine. */
    public static final boolean DIESEL_GENERATORS = loaded("createdieselgenerators");

    private Mods() { }

    public static boolean loaded(String id) {
        var mods = ModList.get();
        return mods != null && mods.isLoaded(id);
    }
}
