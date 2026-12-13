package ru.bowcart;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.function.Predicate;

public class BowCartClient implements ClientModInitializer {
    private static final int MIN_DELAY = 4;
    private static final int MAX_DELAY = 60;
    private static boolean drawing;

    private KeyMapping key;
    private int drawTicks = 5;
    private int ticks;
    private int bowSlot;
    private int oldSlot;
    private BlockPos rail;

    public static boolean isDrawing() {
        return drawing;
    }

    @Override
    public void onInitializeClient() {
        loadConfig();
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("bowcart", "main"));
        key = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bowcart.fire", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, category));
        ClientTickEvents.START_CLIENT_TICK.register(this::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> dispatcher.register(
                ClientCommandManager.literal("bowcart")
                        .executes(context -> {
                            context.getSource().sendFeedback(Component.literal("Задержка выстрела: " + describe()
                                    + ". Изменить: /bowcart <" + MIN_DELAY + "-" + MAX_DELAY + ">"));
                            return 1;
                        })
                        .then(ClientCommandManager.argument("ticks", IntegerArgumentType.integer(MIN_DELAY, MAX_DELAY))
                                .executes(context -> {
                                    drawTicks = IntegerArgumentType.getInteger(context, "ticks");
                                    boolean saved = saveConfig();
                                    context.getSource().sendFeedback(Component.literal("Задержка выстрела: " + describe()
                                            + (saved ? "" : " (не удалось сохранить в файл)")));
                                    return 1;
                                }))));
    }

    private void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean pressed = false;
        while (key.consumeClick()) pressed = true;

        if (player == null || mc.level == null || mc.gameMode == null) {
            drawing = false;
            return;
        }
        if (drawing) {
            continueDraw(mc, player);
        } else if (pressed && mc.screen == null && !player.isSpectator() && !player.isUsingItem()) {
            start(mc, player);
        }
    }

    /** Всё в один тик: рельса, вагонетка, начало натяжения. */
    private void start(Minecraft mc, LocalPlayer player) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            say(player, "Наведись на блок рядом (не дальше 4 блоков)");
            return;
        }

        BlockPos looked = hit.getBlockPos();
        boolean hasRail = mc.level.getBlockState(looked).is(BlockTags.RAILS);
        BlockPos target = hasRail || mc.level.getBlockState(looked).canBeReplaced() ? looked : looked.relative(hit.getDirection());

        int railSlot = find(player, s -> s.is(ItemTags.RAILS));
        int cartSlot = find(player, s -> s.is(Items.TNT_MINECART));
        int bow = find(player, s -> s.is(Items.BOW) && hasFlame(s));
        if (!hasRail && railSlot < 0) { say(player, "Нет рельс в хотбаре"); return; }
        if (cartSlot < 0) { say(player, "Нет вагонетки с динамитом в хотбаре"); return; }
        if (bow < 0) { say(player, "Нужен лук с «Воспламенением» в хотбаре"); return; }
        if (!player.hasInfiniteMaterials() && player.getProjectile(player.getInventory().getItem(bow)).isEmpty()) {
            say(player, "Нет стрел");
            return;
        }

        oldSlot = player.getInventory().getSelectedSlot();

        if (!mc.level.getBlockState(target).is(BlockTags.RAILS)) {
            BlockPos floor = target.below();
            player.getInventory().setSelectedSlot(railSlot);
            mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(target), Direction.UP, floor, false));
            if (!mc.level.getBlockState(target).is(BlockTags.RAILS)) {
                player.getInventory().setSelectedSlot(oldSlot);
                say(player, "Сюда рельсу не поставить");
                return;
            }
        }

        player.getInventory().setSelectedSlot(cartSlot);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atBottomCenterOf(target).add(0, 0.0625, 0), Direction.UP, target, false));

        rail = target;
        bowSlot = bow;
        ticks = 0;
        player.getInventory().setSelectedSlot(bowSlot);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        drawing = true;
    }

    private void continueDraw(Minecraft mc, LocalPlayer player) {
        // игрок сменил слот, открыл меню или лук не натянулся — отмена
        if (player.getInventory().getSelectedSlot() != bowSlot || mc.screen != null
                || (!player.isUsingItem() && ticks > 1)) {
            drawing = false;
            return;
        }
        if (++ticks < drawTicks) return;

        float charge = Math.min(ticks / 20f, 1f);
        float power = Math.min((charge * charge + charge * 2) / 3, 1f);
        float[] aim = aim(player, power * 3.0);
        if (aim == null) {
            // цель пока не достать — тянем дольше
            if (ticks < Math.max(drawTicks, 20)) return;
            aim = new float[]{player.getYRot(), player.getXRot()};
        }

        player.setYRot(aim[0]);
        player.setXRot(aim[1]);
        player.connection.send(new ServerboundMovePlayerPacket.Rot(aim[0], aim[1], player.onGround(), player.horizontalCollision));
        drawing = false;
        mc.gameMode.releaseUsingItem(player);
        player.getInventory().setSelectedSlot(oldSlot);
    }

    /** Подбирает yaw/pitch так, чтобы стрела прилетела в центр вагонетки. null — не долетит. */
    private float[] aim(LocalPlayer player, double speed) {
        Vec3 start = new Vec3(player.getX(), player.getEyeY() - 0.1, player.getZ());
        Vec3 goal = new Vec3(rail.getX() + 0.5, rail.getY() + 0.4, rail.getZ() + 0.5);
        double dx = goal.x - start.x;
        double dz = goal.z - start.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        double height = goal.y - start.y;

        // угол вверх: чем больше, тем выше стрела проходит над целью
        double low = -89, high = 45;
        if (heightAt(speed, high, distance) < height) return null;
        for (int i = 0; i < 30; i++) {
            double mid = (low + high) / 2;
            if (heightAt(speed, mid, distance) < height) low = mid;
            else high = mid;
        }
        return new float[]{yaw, (float) -high};
    }

    private static double heightAt(double speed, double angle, double distance) {
        double vx = speed * Math.cos(Math.toRadians(angle));
        double vy = speed * Math.sin(Math.toRadians(angle));
        double x = 0, y = 0;
        for (int i = 0; i < 100; i++) {
            if (x + vx >= distance) {
                return vx > 1e-6 ? y + vy * (distance - x) / vx : y;
            }
            x += vx;
            y += vy;
            vx *= 0.99;
            vy = vy * 0.99 - 0.05;
        }
        return -1000;
    }

    private static int find(LocalPlayer player, Predicate<ItemStack> test) {
        for (int i = 0; i < 9; i++) {
            if (test.test(player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private static boolean hasFlame(ItemStack stack) {
        return stack.getEnchantments().keySet().stream().anyMatch(e -> e.is(Enchantments.FLAME));
    }

    private static void say(LocalPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    private String describe() {
        return String.format(java.util.Locale.ROOT, "%d тиков (%.2f сек)", drawTicks, drawTicks / 20.0);
    }

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("bowcart.properties");
    }

    private void loadConfig() {
        Path file = configFile();
        if (!Files.exists(file)) {
            saveConfig();
            return;
        }
        try (var in = Files.newInputStream(file)) {
            Properties p = new Properties();
            p.load(in);
            int value = Integer.parseInt(p.getProperty("drawTicks", "5").trim());
            drawTicks = Math.max(MIN_DELAY, Math.min(MAX_DELAY, value));
        } catch (IOException | NumberFormatException e) {
            drawTicks = 5;
        }
    }

    private boolean saveConfig() {
        try {
            Files.writeString(configFile(), "# delay before the shot, in ticks (4-60). 20 ticks = 1 sec\ndrawTicks=" + drawTicks + "\n");
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
