package ru.itemlook;

import java.util.List;

/**
 * Single source of truth for the per-item editor.
 *
 * The catalog deliberately stores Minecraft registry paths rather than Item instances:
 * it is safe to read before the client registry is ready and can be shared by the
 * editor, texture pipeline and configuration migration code.
 */
public final class ItemCatalog {
    private ItemCatalog() { }

    public enum Category {
        SWORDS("Мечи", "sword"),
        TOOLS("Инструменты", "tool"),
        APPLES("Яблоки", "apple"),
        FOOD("Еда", "food"),
        TOTEMS("Тотемы", "totem"),
        POTIONS("Зелья", "potion"),
        OTHER("Другое", "other");

        private final String title;
        private final String key;

        Category(String title, String key) {
            this.title = title;
            this.key = key;
        }

        public String title() { return title; }
        public String key() { return key; }
    }

    public enum EditorKind {
        CHOICE, COLOR, COLOR_AND_CHOICE, PLACEHOLDER
    }

    public record Entry(
            Category category,
            String registryId,
            String title,
            EditorKind editorKind,
            List<String> choices,
            int defaultChoice
    ) {
        public Entry {
            if (category == null || registryId == null || registryId.isBlank()
                    || title == null || title.isBlank() || editorKind == null || choices == null) {
                throw new IllegalArgumentException("Invalid item catalog entry");
            }
            choices = List.copyOf(choices);
            if (!choices.isEmpty() && (defaultChoice < 0 || defaultChoice >= choices.size())) {
                throw new IllegalArgumentException("Default choice is outside the choice list: " + registryId);
            }
        }

        /** Stable, item-specific configuration key; never shared by a whole category. */
        public String configKey() {
            return "editor.item." + category.key() + "." + registryId.replace(':', '.');
        }

        public String colorKey() { return configKey() + ".color"; }
        public String textureKey() { return configKey() + ".texture"; }
    }

    private static Entry choice(Category category, String id, String title, String... choices) {
        return new Entry(category, id, title, EditorKind.CHOICE, List.of(choices), 0);
    }

    private static Entry color(Category category, String id, String title) {
        return new Entry(category, id, title, EditorKind.COLOR, List.of(), 0);
    }

    private static Entry colorAndChoice(Category category, String id, String title, String... choices) {
        return new Entry(category, id, title, EditorKind.COLOR_AND_CHOICE, List.of(choices), 0);
    }

    private static Entry placeholder(Category category, String id, String title) {
        return new Entry(category, id, title, EditorKind.PLACEHOLDER, List.of("Не придумано"), 0);
    }

    private static final List<Entry> ENTRIES = List.of(
            // Sword order is intentional: strongest first, as requested.
            choice(Category.SWORDS, "minecraft:netherite_sword", "Незеритовый меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:diamond_sword", "Алмазный меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:iron_sword", "Железный меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:copper_sword", "Медный меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:golden_sword", "Золотой меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:stone_sword", "Каменный меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),
            choice(Category.SWORDS, "minecraft:wooden_sword", "Деревянный меч",
                    "Меч с картинкой", "Кнут", "Выкл", "Своя"),

            color(Category.TOOLS, "minecraft:netherite_pickaxe", "Незеритовая кирка"),
            color(Category.TOOLS, "minecraft:diamond_pickaxe", "Алмазная кирка"),
            color(Category.TOOLS, "minecraft:iron_pickaxe", "Железная кирка"),
            color(Category.TOOLS, "minecraft:copper_pickaxe", "Медная кирка"),
            color(Category.TOOLS, "minecraft:golden_pickaxe", "Золотая кирка"),
            color(Category.TOOLS, "minecraft:stone_pickaxe", "Каменная кирка"),
            color(Category.TOOLS, "minecraft:wooden_pickaxe", "Деревянная кирка"),
            color(Category.TOOLS, "minecraft:netherite_axe", "Незеритовый топор"),
            color(Category.TOOLS, "minecraft:diamond_axe", "Алмазный топор"),
            color(Category.TOOLS, "minecraft:iron_axe", "Железный топор"),
            color(Category.TOOLS, "minecraft:copper_axe", "Медный топор"),
            color(Category.TOOLS, "minecraft:golden_axe", "Золотой топор"),
            color(Category.TOOLS, "minecraft:stone_axe", "Каменный топор"),
            color(Category.TOOLS, "minecraft:wooden_axe", "Деревянный топор"),
            color(Category.TOOLS, "minecraft:netherite_shovel", "Незеритовая лопата"),
            color(Category.TOOLS, "minecraft:diamond_shovel", "Алмазная лопата"),
            color(Category.TOOLS, "minecraft:iron_shovel", "Железная лопата"),
            color(Category.TOOLS, "minecraft:copper_shovel", "Медная лопата"),
            color(Category.TOOLS, "minecraft:golden_shovel", "Золотая лопата"),
            color(Category.TOOLS, "minecraft:stone_shovel", "Каменная лопата"),
            color(Category.TOOLS, "minecraft:wooden_shovel", "Деревянная лопата"),
            color(Category.TOOLS, "minecraft:netherite_hoe", "Незеритовая мотыга"),
            color(Category.TOOLS, "minecraft:diamond_hoe", "Алмазная мотыга"),
            color(Category.TOOLS, "minecraft:iron_hoe", "Железная мотыга"),
            color(Category.TOOLS, "minecraft:copper_hoe", "Медная мотыга"),
            color(Category.TOOLS, "minecraft:golden_hoe", "Золотая мотыга"),
            color(Category.TOOLS, "minecraft:stone_hoe", "Каменная мотыга"),
            color(Category.TOOLS, "minecraft:wooden_hoe", "Деревянная мотыга"),

            choice(Category.APPLES, "minecraft:golden_apple", "Золотое яблоко", "Обычное", "Своя"),
            choice(Category.APPLES, "minecraft:enchanted_golden_apple", "Зачарованное золотое яблоко", "Обычное", "Своя"),

            color(Category.FOOD, "minecraft:bread", "Хлеб"),
            color(Category.FOOD, "minecraft:carrot", "Морковь"),
            color(Category.FOOD, "minecraft:potato", "Картофель"),
            color(Category.FOOD, "minecraft:baked_potato", "Печёный картофель"),
            color(Category.FOOD, "minecraft:cookie", "Печенье"),
            color(Category.FOOD, "minecraft:melon_slice", "Арбуз"),
            color(Category.FOOD, "minecraft:pumpkin_pie", "Тыквенный пирог"),
            color(Category.FOOD, "minecraft:beetroot", "Свёкла"),
            color(Category.FOOD, "minecraft:beetroot_soup", "Свекольный суп"),
            color(Category.FOOD, "minecraft:cooked_beef", "Стейк"),
            color(Category.FOOD, "minecraft:cooked_porkchop", "Жареная свинина"),
            color(Category.FOOD, "minecraft:cooked_chicken", "Жареная курица"),
            color(Category.FOOD, "minecraft:cooked_mutton", "Жареная баранина"),
            color(Category.FOOD, "minecraft:cooked_rabbit", "Жареный кролик"),
            color(Category.FOOD, "minecraft:cooked_cod", "Жареная треска"),
            color(Category.FOOD, "minecraft:cooked_salmon", "Жареный лосось"),

            choice(Category.TOTEMS, "minecraft:totem_of_undying", "Тотем бессмертия",
                    "Круглый", "Тотем", "Выкл", "Своё"),

            colorAndChoice(Category.POTIONS, "minecraft:potion", "Зелье", "Обычное", "Своя"),
            colorAndChoice(Category.POTIONS, "minecraft:splash_potion", "Взрывное зелье", "Обычное", "Своя"),
            colorAndChoice(Category.POTIONS, "minecraft:lingering_potion", "Туманное зелье", "Обычное", "Своя"),

            placeholder(Category.OTHER, "minecraft:other", "Остальные предметы")
    );

    public static List<Entry> all() { return ENTRIES; }

    public static List<Entry> in(Category category) {
        return ENTRIES.stream().filter(entry -> entry.category() == category).toList();
    }

    public static Entry find(String registryId) {
        return ENTRIES.stream().filter(entry -> entry.registryId().equals(registryId)).findFirst().orElse(null);
    }
}
