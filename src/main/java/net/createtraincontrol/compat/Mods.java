package net.createtraincontrol.compat;

import net.neoforged.fml.ModList;

/**
 * The optional mods this mod works with. Create is the only required mod. Classes that name another
 * mod's types are loaded only behind these flags.
 */
public final class Mods {
    /** Create Diesel Generators: the sound of the underfloor diesel engine. */
    public static final boolean DIESEL_GENERATORS = loaded("createdieselgenerators");

    private Mods() { }

    public static boolean loaded(String id) {
        var mods = ModList.get();
        return mods != null && mods.isLoaded(id);
    }
}
