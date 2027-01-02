package ru.itemlook;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Pressed keys and the equipment of the player under the crosshair. */
final class Hud {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static LivingEntity target;
    private static long seen;

    private Hud() {}

    static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;
        if (ItemLook.get("glow.on", 0) == 1 && mc.options.getCameraType().isFirstPerson()) glow(g, mc);
        if (ItemLook.get("keys.on", 0) == 1) keys(g, mc);
        if (ItemLook.get("armor.on", 0) == 1) armor(g, mc);
    }

    private static void glow(GuiGraphics g, Minecraft mc) {
        var p = mc.player;
        float swing = (float) Math.sin(p.getAttackAnim(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)) * Math.PI);
        float use = p.isUsingItem() ? .8f : 0;
        int rgb = Players.COLORS[Math.floorMod(ItemLook.get("glow.color", 0), Players.COLORS.length)];
        int size = g.guiHeight() * 3 / 4;
        for (int side = 0; side < 2; side++) {
            float k = side == 1 ? Math.max(swing, use) : use;
            if (k <= .02f) continue;
            int x = (int) (g.guiWidth() * (side == 1 ? .74 - .12 * swing : .26)) - size / 2, y = g.guiHeight() - size * 2 / 3;
            g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("itemlook", "textures/glow.png"),
                    x, y, 0f, 0f, size, size, 64, 64, 64, 64, (int) (170 * k) << 24 | rgb);
        }
    }

    /** position setting in percent of the free screen space */
    private static int place(String key, int def, int screen, int size) {
        return Math.round((screen - size) * ItemLook.get(key, def) / 100f);
    }

    private static void keys(GuiGraphics g, Minecraft mc) {
        int x = place("keys.x", 2, g.guiWidth(), 62), y = place("keys.y", 45, g.guiHeight(), 74);
        var o = mc.options;
        key(g, mc, "W", x + 21, y, 20, o.keyUp.isDown());
        key(g, mc, "A", x, y + 21, 20, o.keyLeft.isDown());
        key(g, mc, "S", x + 21, y + 21, 20, o.keyDown.isDown());
        key(g, mc, "D", x + 42, y + 21, 20, o.keyRight.isDown());
        key(g, mc, "SPACE", x, y + 42, 62, o.keyJump.isDown());
        key(g, mc, "LMB", x, y + 58, 30, o.keyAttack.isDown());
        key(g, mc, "RMB", x + 32, y + 58, 30, o.keyUse.isDown());
    }

    private static void key(GuiGraphics g, Minecraft mc, String label, int x, int y, int w, boolean down) {
        int h = w == 20 ? 20 : label.equals("SPACE") ? 14 : 16;
        int fill = down ? 0xE0A873FF : 0x90160F2A;
        g.fill(x + 1, y, x + w - 1, y + h, fill);
        g.fill(x, y + 1, x + 1, y + h - 1, fill);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, fill);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, down ? 0xFFFFFFFF : 0xFF7A5BC0);
        g.drawString(mc.font, label, x + (w - mc.font.width(label)) / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    /** the nearest visible player on the line of sight, up to 32 blocks */
    private static LivingEntity aimed(Minecraft mc) {
        Vec3 from = mc.player.getEyePosition(), to = from.add(mc.player.getViewVector(1).scale(32));
        LivingEntity best = null;
        double near = Double.MAX_VALUE;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity e) || e == mc.player || e.isInvisible()) continue;
            if (!(e instanceof Player) && !Players.testTargets) continue;
            var hit = e.getBoundingBox().inflate(.15).clip(from, to);
            if (hit.isEmpty() || !mc.player.hasLineOfSight(e)) continue;
            double d = hit.get().distanceToSqr(from);
            if (d < near) { near = d; best = e; }
        }
        return best;
    }

    private static void armor(GuiGraphics g, Minecraft mc) {
        long now = System.currentTimeMillis();
        LivingEntity look = aimed(mc);
        if (look != null) { target = look; seen = now; }
        if (target == null || now - seen > 3000 || target.isRemoved() || target.isInvisible() || target.level() != mc.level) return;
        int x = place("armor.x", 98, g.guiWidth(), 122), y = place("armor.y", 40, g.guiHeight(), 42);
        g.fill(x, y, x + 122, y + 42, 0xA0160F2A);
        g.fill(x, y, x + 122, y + 1, 0xFF9F6BFF);
        g.drawString(mc.font, mc.font.plainSubstrByWidth(target.getName().getString(), 112), x + 5, y + 4, 0xFFFFFFFF);
        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = target.getItemBySlot(SLOTS[i]);
            int sx = x + 4 + i * 19;
            g.fill(sx, y + 15, sx + 17, y + 32, 0x50FFFFFF);
            if (stack.isEmpty()) continue;
            g.renderItem(stack, sx, y + 15);
            g.renderItemDecorations(mc.font, stack, sx, y + 15);    // durability bar and count
            if (stack.isDamageableItem()) {
                String left = "" + (stack.getMaxDamage() - stack.getDamageValue());
                g.pose().pushMatrix();
                g.pose().translate(sx + 8.5f, y + 34);
                g.pose().scale(.6f, .6f);
                g.drawString(mc.font, left, -mc.font.width(left) / 2, 0, 0xFFFFFFFF);
                g.pose().popMatrix();
            }
        }
    }
}
