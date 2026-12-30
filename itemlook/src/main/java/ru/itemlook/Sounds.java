package ru.itemlook;

/** The sound events of the mod. Each can use the built-in clip, stay silent/vanilla, or a library file. */
final class Sounds {
    private Sounds() { }

    static final int MOD = 0, OFF = 1, FILE = 2;
    static final int SWORD = 0, TOTEM = 1, APPLE = 2, SHOT = 3, HIT = 4, KILL = 5, MACE = 6, POTION = 7, FOOD = 8;
    static final String[] IDS = {"sword", "totem", "apple", "shot", "hit", "kill", "mace", "potion", "food"};
    static final String[] TITLES = {"Удар мечом", "Тотем", "Золотое яблоко", "Выстрел лука и арбалета",
            "Попадание стрелой", "Убийство стрелой", "Булава", "Зелье", "Обычная еда"};
    /** empty: the mod has no clip of its own, so "off" is the default */
    static final String[][] BUILT_IN = {{"sword"}, {"totem"}, {"apple"}, {"shot1", "shot2"}, {"hit"}, {"kill"}, {"mace"}, {}, {}};

    static int mode(int i) {
        int def = BUILT_IN[i].length == 0 ? OFF : MOD;
        return ItemLook.get("sound." + IDS[i] + ".mode", def);
    }
}
