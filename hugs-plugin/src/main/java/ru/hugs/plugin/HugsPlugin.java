package ru.hugs.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.*;

public final class HugsPlugin extends JavaPlugin implements Listener, TabExecutor {
    static final String CHANNEL = "hugs:play";

    enum Act {
        PAT(0, "погладить по голове", "погладил(а) по голове", 70, 0.7),
        HUG(1, "обнять", "обнял(а)", 80, 0.55),
        HIGHFIVE(2, "дать пять", "дал(а) пять", 40, 1.0);
        final int id, ticks;
        final String ask, did;
        final double gap;
        Act(int id, String ask, String did, int ticks, double gap) { this.id = id; this.ask = ask; this.did = did; this.ticks = ticks; this.gap = gap; }
    }

    record Request(UUID actor, Act act, long expires) { }

    private final Map<UUID, Request> pending = new HashMap<>();   // key: the player who has to accept
    private final Set<UUID> busy = new HashSet<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        getServer().getPluginManager().registerEvents(this, this);
        for (String c : List.of("pat", "hug", "highfive", "hugs")) {
            var cmd = getCommand(c);
            if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        }
    }

    // ------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player me)) { sender.sendMessage("Только для игроков."); return true; }
        String n = cmd.getName().toLowerCase(Locale.ROOT);
        if (n.equals("hugs")) {
            if (args.length == 0) return false;
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "accept" -> accept(me);
                case "deny" -> deny(me);
                default -> { return false; }
            }
            return true;
        }
        if (args.length < 1) return false;
        Act act = switch (n) { case "pat" -> Act.PAT; case "hug" -> Act.HUG; default -> Act.HIGHFIVE; };
        request(me, act, args[0]);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (cmd.getName().equalsIgnoreCase("hugs")) {
            if (args.length == 1) for (String s : List.of("accept", "deny")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 1) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT)) && !p.equals(sender)) out.add(p.getName());
        }
        return out;
    }

    private void request(Player me, Act act, String nick) {
        Player target = Bukkit.getPlayer(nick);
        if (target == null || target.equals(me)) { me.sendMessage(Component.text("Игрок не найден.", NamedTextColor.RED)); return; }
        if (!close(me, target, getConfig().getDouble("max-distance", 4.0))) {
            me.sendMessage(Component.text("Подойди ближе к " + target.getName() + ".", NamedTextColor.RED)); return;
        }
        if (busy.contains(me.getUniqueId()) || busy.contains(target.getUniqueId())) {
            me.sendMessage(Component.text("Сейчас кто-то из вас занят.", NamedTextColor.RED)); return;
        }
        long now = System.currentTimeMillis();
        Long cd = cooldown.get(me.getUniqueId());
        if (cd != null && cd > now) {
            me.sendMessage(Component.text("Подожди " + ((cd - now + 999) / 1000) + " с.", NamedTextColor.RED)); return;
        }
        Request req = new Request(me.getUniqueId(), act, now + getConfig().getLong("request-seconds", 30) * 1000L);
        pending.put(target.getUniqueId(), req);
        cooldown.put(me.getUniqueId(), now + getConfig().getLong("cooldown-seconds", 8) * 1000L);

        me.sendMessage(Component.text("Запрос отправлен: " + target.getName() + " должен принять.", NamedTextColor.GRAY));
        target.sendMessage(Component.text(me.getName() + " хочет " + act.ask + " тебя. ", NamedTextColor.YELLOW)
                .append(Component.text("[Принять]", NamedTextColor.GREEN, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/hugs accept")))
                .append(Component.text(" "))
                .append(Component.text("[Отказать]", NamedTextColor.RED, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand("/hugs deny"))));

        UUID tid = target.getUniqueId();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (pending.get(tid) == req) {
                pending.remove(tid);
                Player a = Bukkit.getPlayer(req.actor());
                if (a != null) a.sendMessage(Component.text("Запрос не принят вовремя.", NamedTextColor.GRAY));
            }
        }, getConfig().getLong("request-seconds", 30) * 20L);
    }

    private void deny(Player me) {
        Request req = pending.remove(me.getUniqueId());
        if (req == null) { me.sendMessage(Component.text("Запросов нет.", NamedTextColor.GRAY)); return; }
        Player a = Bukkit.getPlayer(req.actor());
        if (a != null) a.sendMessage(Component.text(me.getName() + " отказался(ась).", NamedTextColor.RED));
    }

    private void accept(Player me) {
        Request req = pending.remove(me.getUniqueId());
        if (req == null || req.expires() < System.currentTimeMillis()) { me.sendMessage(Component.text("Запросов нет.", NamedTextColor.GRAY)); return; }
        Player a = Bukkit.getPlayer(req.actor());
        if (a == null) { me.sendMessage(Component.text("Игрок вышел.", NamedTextColor.RED)); return; }
        if (!close(a, me, getConfig().getDouble("max-distance", 4.0) + 1.0)) {
            me.sendMessage(Component.text("Вы слишком далеко друг от друга.", NamedTextColor.RED));
            a.sendMessage(Component.text("Вы слишком далеко друг от друга.", NamedTextColor.RED)); return;
        }
        if (busy.contains(a.getUniqueId()) || busy.contains(me.getUniqueId())) { me.sendMessage(Component.text("Сейчас кто-то занят.", NamedTextColor.RED)); return; }
        start(a, me, req.act());
    }

    private static boolean close(Player a, Player b, double max) {
        return a.getWorld().equals(b.getWorld()) && a.getLocation().distance(b.getLocation()) <= max;
    }

    // ------------------------------------------------------------ the scene

    private static float yawTo(Location from, Location to) {
        return (float) Math.toDegrees(-Math.atan2(to.getX() - from.getX(), to.getZ() - from.getZ()));
    }

    private void start(Player actor, Player target, Act act) {
        busy.add(actor.getUniqueId());
        busy.add(target.getUniqueId());

        Location tl = target.getLocation();
        Location al = actor.getLocation();
        // actor steps to the right distance in front of the target when the way is free
        double dx = al.getX() - tl.getX(), dz = al.getZ() - tl.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        Location dest = al.clone();
        if (len > 0.01) {
            Location c = tl.clone().add(dx / len * act.gap, 0, dz / len * act.gap);
            if (c.getBlock().isPassable() && c.clone().add(0, 1, 0).getBlock().isPassable()
                    && !c.clone().add(0, -0.1, 0).getBlock().isPassable()) dest = c;
        }
        dest.setYaw(yawTo(dest, tl));
        dest.setPitch(0);
        actor.teleport(dest);
        Location back = tl.clone();
        back.setYaw(yawTo(tl, dest));
        back.setPitch(0);
        target.teleport(back);

        byte[] data = payload(act, actor.getUniqueId(), target.getUniqueId());
        double r = getConfig().getDouble("broadcast-radius", 64.0);
        for (Player p : actor.getWorld().getPlayers())
            if (p.getLocation().distance(dest) <= r) p.sendPluginMessage(this, CHANNEL, data);

        actor.sendMessage(Component.text("Ты " + act.did + " " + target.getName() + ".", NamedTextColor.GREEN));
        target.sendMessage(Component.text(actor.getName() + " " + act.did + " тебя.", NamedTextColor.GREEN));

        Location mid = dest.clone().add(back).multiply(0.5).add(0, 2.0, 0);
        Bukkit.getScheduler().runTaskLater(this, () -> effect(act, mid), 10L);
        if (act != Act.HIGHFIVE) {
            for (int t = 25; t < act.ticks - 10; t += 20) Bukkit.getScheduler().runTaskLater(this, () -> effect(act, mid), t);
        } else {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                mid.getWorld().playSound(mid, Sound.ENTITY_PLAYER_ATTACK_WEAK, 1f, 1.4f);
                mid.getWorld().spawnParticle(Particle.CRIT, mid.clone().add(0, -0.4, 0), 12, 0.2, 0.2, 0.2, 0.1);
            }, 20L);
        }
        Bukkit.getScheduler().runTaskLater(this, () -> {
            busy.remove(actor.getUniqueId());
            busy.remove(target.getUniqueId());
        }, act.ticks + 2L);
    }

    private static void effect(Act act, Location where) {
        if (act == Act.HIGHFIVE) return;
        where.getWorld().spawnParticle(Particle.HEART, where, 3, 0.25, 0.1, 0.25, 0);
    }

    private static byte[] payload(Act act, UUID actor, UUID target) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bos);
            out.writeByte(act.id);
            out.writeLong(actor.getMostSignificantBits());
            out.writeLong(actor.getLeastSignificantBits());
            out.writeLong(target.getMostSignificantBits());
            out.writeLong(target.getLeastSignificantBits());
            out.writeShort(act.ticks);
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ keep the two players in place

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!busy.contains(e.getPlayer().getUniqueId())) return;
        Location f = e.getFrom(), t = e.getTo();
        if (t == null) return;
        if (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ()) {
            Location keep = f.clone();
            keep.setYaw(t.getYaw());
            keep.setPitch(t.getPitch());
            e.setTo(keep);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        busy.remove(id);
        pending.remove(id);
        cooldown.remove(id);
    }
}
