package sonar.fluxnetworks;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** One directory per server, shared by all dimensions. Only metadata lives here. */
public final class Networks extends SavedData {
    public static final int NONE = 0, USER = 1, ADMIN = 2, OWNER = 3;
    public static final int PUBLIC = 0, PASSWORD = 1, PRIVATE = 2;
    private static final Codec<UUID> UUID_KEY = Codec.STRING.xmap(UUID::fromString, UUID::toString);
    private static final Codec<Kind> KIND = Codec.STRING.xmap(Kind::valueOf, Kind::name);
    public record Member(String name, int role) {
        static final Codec<Member> CODEC = RecordCodecBuilder.create(b -> b.group(
                Codec.STRING.fieldOf("name").forGetter(Member::name),
                Codec.INT.fieldOf("role").forGetter(Member::role)
        ).apply(b, Member::new));
    }

    public record Location(GlobalPos pos, Kind kind, String name) {
        static final Codec<Location> CODEC = RecordCodecBuilder.create(b -> b.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(Location::pos),
                KIND.fieldOf("kind").forGetter(Location::kind),
                Codec.STRING.fieldOf("name").forGetter(Location::name)
        ).apply(b, Location::new));
    }

    public record Wireless(int network, int slots) {
        static final Codec<Wireless> CODEC = RecordCodecBuilder.create(b -> b.group(
                Codec.INT.fieldOf("network").forGetter(Wireless::network),
                Codec.INT.fieldOf("slots").forGetter(Wireless::slots)
        ).apply(b, Wireless::new));
    }

    public interface Device {
        Grid.Port port();
        GlobalPos position();
        Settings settings();
        void disconnect();
    }

    public static final class Network {
        static final Codec<Network> CODEC = RecordCodecBuilder.create(b -> b.group(
                Codec.INT.fieldOf("id").forGetter(n -> n.id),
                Codec.STRING.fieldOf("name").forGetter(n -> n.name),
                Codec.INT.fieldOf("color").forGetter(n -> n.color),
                Codec.INT.fieldOf("mode").forGetter(n -> n.mode),
                Codec.STRING.fieldOf("verifier").forGetter(n -> n.verifier),
                Codec.unboundedMap(UUID_KEY, Member.CODEC).fieldOf("members").forGetter(n -> n.members),
                Location.CODEC.listOf().fieldOf("locations").forGetter(n -> List.copyOf(n.locations.values()))
        ).apply(b, Network::new));

        public final int id;
        public String name, verifier;
        public int color, mode;
        public final Map<UUID, Member> members;
        public final Map<GlobalPos, Location> locations = new LinkedHashMap<>();
        public final Map<GlobalPos, Device> loaded = new HashMap<>();
        public final Grid grid = new Grid();
        private GlobalPos controller;

        private Network(int id, String name, int color, int mode, String verifier,
                        Map<UUID, Member> members, List<Location> known) {
            this.id = id;
            this.name = name;
            this.color = color;
            this.mode = mode;
            this.verifier = verifier;
            this.members = new LinkedHashMap<>(members);
            for (Location loc : known) {
                locations.put(loc.pos, loc);
                if (loc.kind == Kind.CONTROLLER) controller = loc.pos;
            }
        }

        public int role(UUID player) {
            Member m = members.get(player);
            return m == null ? (mode == PUBLIC ? USER : NONE) : m.role;
        }

        public boolean canJoin(Device d) {
            return d.port().kind != Kind.CONTROLLER || controller == null || controller.equals(d.position());
        }

        public boolean attach(Device d, Networks data) {
            if (!canJoin(d)) return false;
            GlobalPos key = d.position();
            Location loc = new Location(key, d.port().kind, d.settings().name());
            if (loc.kind == Kind.CONTROLLER) controller = key;
            if (!loc.equals(locations.put(key, loc))) data.setDirty();
            Device previous = loaded.put(key, d);
            if (previous != null && previous != d) grid.leave(previous.port());
            grid.join(d.port());
            grid.invalidate();
            return true;
        }

        public void detach(Device d, Networks data, boolean destroyed) {
            GlobalPos key = d.position();
            if (loaded.remove(key, d)) grid.leave(d.port());
            if (destroyed && !loaded.containsKey(key)) {
                locations.remove(key);
                if (key.equals(controller)) controller = null;
                data.setDirty();
            }
        }

        public boolean changeRole(UUID actor, boolean operator, UUID target, String name, int role) {
            int mine = operator ? OWNER : role(actor);
            Member previous = members.get(target);
            if (mine < ADMIN || role < NONE || role > OWNER || target.equals(actor)) return false;
            if (previous != null && previous.role == OWNER) return false;
            if (mine < OWNER && (role >= ADMIN || previous != null && previous.role >= ADMIN)) return false;
            if (role == OWNER) members.replaceAll((id, m) -> m.role == OWNER ? new Member(m.name, ADMIN) : m);
            if (role == NONE) members.remove(target);
            else members.put(target, new Member(name, role));
            return true;
        }
    }

    public final Map<Integer, Network> all = new LinkedHashMap<>();
    public final Map<UUID, Wireless> wireless = new HashMap<>();
    public final Set<UUID> superAdmins = new HashSet<>();
    private int lastId;
    public static final Codec<Networks> CODEC = RecordCodecBuilder.create(b -> b.group(
            Codec.INT.fieldOf("last_id").forGetter(d -> d.lastId),
            Network.CODEC.listOf().fieldOf("networks").forGetter(d -> List.copyOf(d.all.values())),
            Codec.unboundedMap(UUID_KEY, Wireless.CODEC).fieldOf("wireless").forGetter(d -> d.wireless),
            UUID_KEY.listOf().fieldOf("super_admins").forGetter(d -> List.copyOf(d.superAdmins))
    ).apply(b, Networks::new));
    private static final SavedDataType<Networks> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("fluxnetworks", "networks"), Networks::new, CODEC, null);

    public Networks() {}
    private Networks(int lastId, List<Network> networks, Map<UUID, Wireless> charging, List<UUID> admins) {
        this.lastId = lastId;
        networks.forEach(n -> all.put(n.id, n));
        wireless.putAll(charging);
        superAdmins.addAll(admins);
    }

    public static Networks get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public Network create(UUID owner, String playerName, String name, int color, int mode, String verifier) {
        Network n = new Network(++lastId, name, color, mode, verifier,
                Map.of(owner, new Member(playerName, OWNER)), List.of());
        all.put(n.id, n);
        setDirty();
        return n;
    }

    public void delete(Network n) {
        List.copyOf(n.loaded.values()).forEach(Device::disconnect);
        wireless.values().removeIf(w -> w.network == n.id);
        all.remove(n.id);
        setDirty();
    }
}
