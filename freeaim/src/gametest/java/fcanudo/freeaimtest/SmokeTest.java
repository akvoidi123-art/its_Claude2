package fcanudo.freeaimtest;

import fcanudo.freeaim.FreeAim;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.MixinEnvironment;

public class SmokeTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext ctx) {
        try (var world = ctx.worldBuilder().create()) {
            ctx.waitTicks(100);
            // loads every mixin target, so a wrong method name fails here
            MixinEnvironment.getCurrentEnvironment().audit();
            System.out.println("SMOKE audit ok");

            var server = world.getServer();
            server.runCommand("gamemode creative @a");
            server.runCommand("tp @a 0 200 0 0 0");
            server.runCommand("fill -2 199 -2 2 199 2 stone");
            server.runCommand("fill -12 195 4 12 207 4 stone");
            server.runCommand("item replace entity @a weapon.mainhand with snowball 16");
            ctx.waitTicks(60);

            var center = look(ctx, 0, 0, "center");
            var right = look(ctx, 0.5, 0, "right");
            var up = look(ctx, 0, -0.5, "up");
            // facing south, screen right is -X
            if (!(right.getBlockPos().getX() < center.getBlockPos().getX())) throw new AssertionError("pick ignores cursor X");
            if (!(up.getBlockPos().getY() > center.getBlockPos().getY())) throw new AssertionError("pick ignores cursor Y");
            ctx.takeScreenshot("up");

            look(ctx, 0.5, 0, "throw");
            ctx.takeScreenshot("right");
            ctx.runOnClient(mc -> mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND));
            ctx.waitTicks(1);
            ctx.runOnClient(mc -> {
                for (var e : mc.level.entitiesForRendering())
                    if (e instanceof Projectile) System.out.println("SMOKE snowball velocity=" + e.getDeltaMovement() + " pos=" + e.position());
            });

            server.runCommand("item replace entity @a weapon.mainhand with fishing_rod");
            ctx.waitTicks(20);
            ctx.runOnClient(mc -> mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND));
            ctx.waitTicks(10);
            server.runCommand("item replace entity @a weapon.mainhand with crossbow[charged_projectiles=[{id:\"minecraft:arrow\"}]]");
            ctx.waitTicks(20);
            ctx.runOnClient(mc -> mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND));
            ctx.waitTicks(10);
            server.runCommand("item replace entity @a weapon.mainhand with spyglass");
            ctx.waitTicks(20);
            ctx.getInput().holdKey(o -> o.keyUse);
            ctx.waitTicks(30);
            ctx.takeScreenshot("spyglass");
            ctx.getInput().releaseKey(o -> o.keyUse);

            float before = ctx.computeOnClient(mc -> mc.player.getYRot());
            look(ctx, 0.99, 0, "edge");
            ctx.waitTicks(20);
            float after = ctx.computeOnClient(mc -> mc.player.getYRot());
            System.out.println("SMOKE edge yaw " + before + " -> " + after);
        }
    }

    private static BlockHitResult look(ClientGameTestContext ctx, double x, double y, String name) {
        ctx.runOnClient(mc -> {
            FreeAim.cursorX = x * mc.getWindow().getGuiScaledWidth() / 2.0;
            FreeAim.cursorY = y * mc.getWindow().getGuiScaledHeight() / 2.0;
        });
        ctx.waitTicks(10);
        BlockHitResult hit = ctx.computeOnClient(mc -> (BlockHitResult) mc.hitResult);
        System.out.println("SMOKE " + name + " " + hit.getType() + " " + hit.getBlockPos());
        return hit;
    }
}
