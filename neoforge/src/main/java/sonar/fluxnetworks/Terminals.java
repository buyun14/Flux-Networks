package sonar.fluxnetworks;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import sonar.fluxnetworks.Networks.*;
import sonar.fluxnetworks.Protocol.*;
import static sonar.fluxnetworks.Networks.*;

/** A server-owned editing session bound to the originating block or held tool. */
final class Terminals {
    private static final Map<UUID, Terminals> OPEN = new HashMap<>();
    private static final Map<UUID, Integer> PASSWORD_COOLDOWN = new HashMap<>();
    private static int sequence;
    private final int id = ++sequence;
    private final ServerPlayer player;
    private final MinecraftServer server;
    private final Networks data;
    private final DeviceEntity origin;
    private final InteractionHand hand;
    private final ItemStack tool;
    private DeviceEntity device;
    private Network net;
    private Tab tab;
    private int page;
    private String filter = "";
    private final List<GlobalPos> positions = new ArrayList<>();
    private final List<UUID> members = new ArrayList<>();
    private boolean busy;
    private Meter lastMeter;

    private Terminals(ServerPlayer p, DeviceEntity d, InteractionHand hand) {
        player = p;
        server = p.level().getServer();
        data = Networks.get(server);
        origin = device = d;
        this.hand = hand;
        tool = hand == null ? ItemStack.EMPTY : p.getItemInHand(hand);
        net = d == null ? null : d.network;
        tab = net == null ? Tab.NETWORKS : Tab.HOME;
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(View.TYPE, View.CODEC);
        r.playToClient(Meter.TYPE, Meter.CODEC);
        r.playToServer(Action.TYPE, Action.CODEC, (a, ctx) -> {
            var s = OPEN.get(ctx.player().getUUID());
            if (s != null && s.player == ctx.player() && s.id == a.session()) s.accept(a);
        });
    }

    static boolean operator(ServerPlayer p) {
        return Config.SUPER.get() && Networks.get(p.level().getServer()).superAdmins.contains(p.getUUID());
    }
    static boolean allowed(ServerPlayer p, Network n) {
        return n != null && (operator(p) || n.role(p.getUUID()) != NONE);
    }
    static void open(ServerPlayer p, DeviceEntity d, InteractionHand hand) {
        if (d != null && d.network != null && !allowed(p, d.network)
                || hand != null && p.getItemInHand(hand).is(FluxNetworks.ADMIN.get()) && !operator(p)) {
            p.sendSystemMessage(Component.translatable("flux.denied"));
            return;
        }
        var s = new Terminals(p, d, hand);
        OPEN.put(p.getUUID(), s);
        s.view(true, "");
    }

    private boolean valid() {
        if (!player.isAlive() || player.hasDisconnected() || player.isRemoved()) return false;
        if (origin != null) {
            if (origin.getLevel() != player.level() || origin.isRemoved() ||
                    !origin.getBlockPos().closerToCenterThan(player.position(), 8) ||
                    origin.network != null && !allowed(player, origin.network)) return false;
        } else if (player.getItemInHand(hand) != tool || tool.isEmpty() ||
                tool.is(FluxNetworks.ADMIN.get()) && !operator(player)) return false;
        return (net == null || data.all.get(net.id) == net && allowed(player, net))
                && (device == null || !device.isRemoved() && device.network == net);
    }

    static void stop(ServerStoppedEvent e) { OPEN.clear(); PASSWORD_COOLDOWN.clear(); }
    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0) return;
        OPEN.values().removeIf(s -> {
            if (!s.valid()) {
                if (!s.player.hasDisconnected()) s.view(false, "closed");
                return true;
            }
            if (s.tab == Tab.HOME || s.tab == Tab.STATS) s.meter();
            return false;
        });
    }

    private int role() { return net == null ? NONE : operator(player) ? OWNER : net.role(player.getUUID()); }
    private void tab(Tab t) { tab = t; filter = ""; page = 0; }

    private void accept(Action a) {
        if (a.op() == Op.CLOSE || !valid()) {
            OPEN.remove(player.getUUID());
            if (a.op() != Op.CLOSE && !player.hasDisconnected()) view(false, "closed");
            return;
        }
        if (busy) return;
        if (a.op() == Op.SELECT || a.op() == Op.CREATE || a.op() == Op.EDIT) {
            var target = data.all.get(a.id());
            boolean verify = a.op() == Op.SELECT && target != null && !allowed(player, target) && target.mode == PASSWORD;
            boolean hash = a.op() != Op.SELECT && a.arg() == PASSWORD && !a.secret().isBlank();
            if (verify || hash) {
                int tick = server.getTickCount();
                if (PASSWORD_COOLDOWN.getOrDefault(player.getUUID(), 0) > tick) { view(false, "wait"); return; }
                PASSWORD_COOLDOWN.put(player.getUUID(), tick + 20);
                busy = true;
                String expected = verify ? target.verifier : "";
                CompletableFuture.supplyAsync(() -> hash ? Password.encode(a.secret()) :
                        Password.matches(a.secret(), expected) ? expected : "").whenCompleteAsync((result, err) -> {
                    busy = false;
                    if (OPEN.get(player.getUUID()) == this && valid())
                        view(false, err == null ? apply(a, result) : "denied");
                }, server);
                return;
            }
        }
        view(false, apply(a, ""));
    }

    private String apply(Action a, String verifier) {
        String text = a.text().strip();
        UUID uuid = player.getUUID();
        switch (a.op()) {
            case TAB -> {
                if (a.arg() < 0 || a.arg() >= Tab.values().length) return "invalid";
                Tab next = Tab.values()[a.arg()];
                if (net == null && next != Tab.NETWORKS && next != Tab.CREATE && next != Tab.HOME) return "offline";
                tab(next);
                return "";
            }
            case FILTER -> {
                filter = text.toLowerCase(Locale.ROOT);
                page = Math.max(0, a.arg());
                return "";
            }
            case SELECT, CREATE -> {
                Network next;
                if (a.op() == Op.SELECT) {
                    next = data.all.get(a.id());
                    if (next == null) return "offline";
                    if (device != null && !next.canJoin(device)) return "controller_exists";
                    if (!allowed(player, next)) {
                        if (next.mode != PASSWORD || verifier.isEmpty() || !verifier.equals(next.verifier)) return "denied";
                        next.members.put(uuid, new Member(player.getGameProfile().name(), USER));
                    }
                } else {
                    if (text.isBlank() || a.arg() < 0 || a.arg() > PRIVATE ||
                            a.arg() == PASSWORD && verifier.isEmpty()) return "invalid";
                    int max = Config.MAX.get();
                    if (!operator(player) && max >= 0 && data.all.values().stream().filter(n -> n.role(uuid) == OWNER).count() >= max)
                        return "maximum";
                    next = data.create(uuid, player.getGameProfile().name(), text, a.flags() & 0xffffff, a.arg(), verifier);
                }
                if (device != null && !device.configure(device.settings().withNetwork(next.id))) return "controller_exists";
                net = next;
                tab(device == null ? Tab.STATS : Tab.HOME);
            }
            case DISCONNECT -> {
                if (device != null) device.disconnect();
                net = null;
                tab(Tab.NETWORKS);
            }
            case SAVE -> {
                if (device == null || a.value() < 0 || Math.abs((long)a.arg()) > 9999) return "invalid";
                device.configure(new Settings(device.networkId, text, a.value(), a.arg(),
                        (a.flags() & 1) != 0, (a.flags() & 2) != 0));
                if (device.forced != ((a.flags() & 4) != 0)) device.force((a.flags() & 4) != 0);
            }
            case DEVICE -> {
                if (net == null || a.id() < 0 || a.id() >= positions.size()) return "offline";
                var selected = net.loaded.get(positions.get(a.id()));
                if (!(selected instanceof DeviceEntity d) || d.isRemoved()) return "offline";
                device = d;
                tab(Tab.HOME);
            }
            case WIRELESS -> {
                if (net == null) return "offline";
                data.wireless.put(uuid, new Wireless(net.id, a.flags() & 63));
                net.grid.wake();
            }
            case MEMBER -> {
                if (role() < ADMIN) return "denied";
                UUID target;
                if (a.id() == -1) {
                    var p = server.getPlayerList().getPlayerByName(text);
                    if (p == null) return "offline";
                    target = p.getUUID();
                    if (net.members.containsKey(target)) return "invalid";
                    text = p.getGameProfile().name();
                } else {
                    if (a.id() < 0 || a.id() >= members.size()) return "invalid";
                    target = members.get(a.id());
                    var m = net.members.get(target);
                    if (m == null) return "invalid";
                    text = m.name();
                }
                if (!net.changeRole(uuid, operator(player), target, text, a.arg())) return "denied";
                if (a.arg() == NONE && data.wireless.get(target) instanceof Wireless w && w.network() == net.id)
                    data.wireless.remove(target);
            }
            case EDIT -> {
                if (role() < ADMIN) return "denied";
                if (text.isBlank() || a.arg() < 0 || a.arg() > PRIVATE) return "invalid";
                if (a.arg() == PASSWORD && verifier.isEmpty() && net.verifier.isEmpty()) return "invalid";
                net.name = text;
                net.mode = a.arg();
                net.color = a.flags() & 0xffffff;
                if (net.mode != PASSWORD || !verifier.isEmpty()) net.verifier = verifier;
                net.loaded.values().forEach(d -> ((DeviceEntity)d).updateVisuals());
            }
            case DELETE -> {
                if (role() < OWNER || a.id() != net.id) return "denied";
                data.delete(net);
                net = null;
                tab(Tab.NETWORKS);
            }
            default -> { return "invalid"; }
        }
        data.setDirty();
        return "saved";
    }

    private void view(boolean open, String feedback) {
        boolean closed = feedback.equals("closed");
        if (closed) { net = null; device = null; tab(Tab.HOME); }
        List<Row> rows = new ArrayList<>();
        positions.clear();
        members.clear();
        if (tab == Tab.NETWORKS) {
            for (Network n : data.all.values()) {
                if (n.mode == PRIVATE && !allowed(player,n)) continue;
                if (!n.name.toLowerCase(Locale.ROOT).contains(filter)) continue;
                rows.add(new Row(n.id, n.name, "#" + n.id, n.color, n.mode));
            }
        } else if (tab == Tab.DEVICES && net != null) {
            for (Location loc : net.locations.values()) {
                var p = loc.pos();
                String detail = p.dimension().identifier().getPath() + " " + p.pos().toShortString();
                String title = loc.name().isEmpty() ? loc.kind().id : loc.name();
                if (!(title + " " + detail).toLowerCase(Locale.ROOT).contains(filter)) continue;
                rows.add(new Row(positions.size(), title, detail, net.color, net.loaded.containsKey(p) ? 1 : 0));
                positions.add(p);
            }
        } else if (tab == Tab.MEMBERS && net != null) {
            net.members.forEach((key, m) -> {
                rows.add(new Row(members.size(), m.name(), "", net.color, m.role()));
                members.add(key);
            });
        }
        page = Math.min(page, Math.max(0, rows.size()-1) / Protocol.ROWS);
        int from = page * Protocol.ROWS;
        var s = device == null ? new Settings(0,"",0,0,false,false) : device.settings();
        var w = data.wireless.get(player.getUUID());
        PacketDistributor.sendToPlayer(player, new View(id, open, tab, net == null ? 0 : net.id,
                net == null ? "" : net.name, net == null ? 0x58cde1 : net.color, role(), net == null ? 0 : net.mode,
                device == null ? "" : device.kind.id, s.name(), s.limit(), s.priority(),
                (s.unlimited()?1:0) | (s.surge()?2:0) | (device != null && device.forced?4:0)
                | (device != null && !device.kind.storage() && Config.CHUNKS.get()?8:0),
                w != null && net != null && w.network() == net.id ? w.slots() : 0,
                rows.subList(from, Math.min(from+Protocol.ROWS, rows.size())), page, rows.size(), feedback));
        lastMeter = null;
        meter();
    }

    private void meter() {
        if (net == null || (tab != Tab.HOME && tab != Tab.STATS)) return;
        var g = net.grid;
        long[] samples = new long[tab == Tab.STATS ? g.history.length : 0];
        for (int i = 0; i < samples.length; i++) samples[i] = g.history[(i+g.cursor)%samples.length];
        var next = new Meter(id, g.averageIn, g.averageOut, g.storage, g.capacity, g.buffer,
                g.size(), g.micros, device == null ? 0 : device.port().flow, device == null ? 0 : device.port().energy, samples);
        if (!next.sameReadings(lastMeter)) {
            PacketDistributor.sendToPlayer(player, next);
            lastMeter = next;
        }
    }
}
