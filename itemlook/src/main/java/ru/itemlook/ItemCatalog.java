package ru.itemlook;

import java.util.ArrayList;
import java.util.List;

/** Every item the editor can change. Registry paths only, so it is safe to read before registries exist. */
public final class ItemCatalog {
    private ItemCatalog() { }

    public enum Category {
        SWORDS("Мечи", "sword"), TOOLS("Инструменты", "tool"), APPLES("Яблоки", "apple"),
        FOOD("Еда", "food"), TOTEMS("Тотемы", "totem"), POTIONS("Зелья", "potion"), ARMOR("Броня", "armor");

        final String title, key;
        Category(String title, String key) { this.title = title; this.key = key; }
    }

    public record Choice(String id, String label) { }

    public record Entry(Category category, String item, String title, List<Choice> choices) {
        String base() { return "editor.item." + category.key + ".minecraft." + item; }
        String lookKey() { return base() + ".look"; }
        String colorKey() { return base() + ".color"; }
        String textureKey() { return base() + ".texture"; }
        /** size, x, y, z, mask */
        String key(String name) { return base() + "." + name; }
        boolean tool() { return category == Category.SWORDS || category == Category.TOOLS; }
    }

    private static final Choice VANILLA = new Choice("vanilla", "Обычный");
    private static final Choice CUSTOM = new Choice("custom", "Своя");
    private static final List<Entry> ENTRIES = new ArrayList<>();

    private static void add(Category c, List<Choice> choices, String... idAndTitle) {
        for (int i = 0; i < idAndTitle.length; i += 2)
            ENTRIES.add(new Entry(c, idAndTitle[i], idAndTitle[i + 1], choices));
    }

    static {
        add(Category.SWORDS, List.of(new Choice("art", "Картинка"), new Choice("whip", "Кнут"), VANILLA, CUSTOM),
                "netherite_sword", "Незеритовый меч", "diamond_sword", "Алмазный меч", "iron_sword", "Железный меч",
                "copper_sword", "Медный меч", "golden_sword", "Золотой меч", "stone_sword", "Каменный меч",
                "wooden_sword", "Деревянный меч");
        String[][] materials = {{"netherite", "Незеритов"}, {"diamond", "Алмазн"}, {"iron", "Железн"},
                {"copper", "Медн"}, {"golden", "Золот"}, {"stone", "Каменн"}, {"wooden", "Деревянн"}};
        // id, noun, feminine
        String[][] tools = {{"pickaxe", "кирка", "f"}, {"axe", "топор", "m"}, {"shovel", "лопата", "f"}, {"hoe", "мотыга", "f"}};
        for (String[] t : tools) for (String[] m : materials) {
            boolean soft = m[0].equals("golden");
            String end = t[2].equals("f") ? "ая" : soft ? "ой" : "ый";
            add(Category.TOOLS, List.of(VANILLA, CUSTOM), m[0] + "_" + t[0], m[1] + end + " " + t[1]);
        }
        add(Category.APPLES, List.of(new Choice("candy", "Конфета"), new Choice("cutout", "Без фона"), VANILLA, CUSTOM),
                "golden_apple", "Золотое яблоко", "enchanted_golden_apple", "Зачарованное яблоко");
        add(Category.FOOD, List.of(VANILLA, CUSTOM),
                "bread", "Хлеб", "carrot", "Морковь", "potato", "Картофель", "baked_potato", "Печёный картофель",
                "cookie", "Печенье", "melon_slice", "Арбуз", "pumpkin_pie", "Тыквенный пирог", "beetroot", "Свёкла",
                "beetroot_soup", "Свекольный суп", "cooked_beef", "Стейк", "cooked_porkchop", "Жареная свинина",
                "cooked_chicken", "Жареная курица", "cooked_mutton", "Жареная баранина", "cooked_rabbit", "Жареный кролик",
                "cooked_cod", "Жареная треска", "cooked_salmon", "Жареный лосось");
        add(Category.TOTEMS, List.of(new Choice("round", "Круглый"), new Choice("shape", "Тотем"), VANILLA, CUSTOM),
                "totem_of_undying", "Тотем бессмертия");
        add(Category.POTIONS, List.of(VANILLA, CUSTOM),
                "potion", "Зелье", "splash_potion", "Взрывное зелье", "lingering_potion", "Туманное зелье");
        String[][] sets = {{"netherite", "Незеритов"}, {"diamond", "Алмазн"}, {"iron", "Железн"}, {"copper", "Медн"},
                {"golden", "Золот"}, {"chainmail", "Кольчужн"}, {"leather", "Кожан"}};
        for (String[] m : sets) {
            boolean soft = m[0].equals("golden");
            add(Category.ARMOR, List.of(VANILLA),
                    m[0] + "_helmet", m[1] + (soft ? "ой" : "ый") + " шлем",
                    m[0] + "_chestplate", m[1] + (soft ? "ой" : "ый") + " нагрудник",
                    m[0] + "_leggings", m[1] + "ые поножи",
                    m[0] + "_boots", m[1] + "ые ботинки");
        }
        add(Category.ARMOR, List.of(VANILLA), "turtle_helmet", "Черепаший панцирь");
    }

    static List<Entry> all() { return ENTRIES; }
    static List<Entry> in(Category c) { return ENTRIES.stream().filter(e -> e.category() == c).toList(); }
}
