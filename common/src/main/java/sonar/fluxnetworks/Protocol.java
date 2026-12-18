package sonar.fluxnetworks;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client requests contain no position or player identity. Targets are resolved by the server session. */
public final class Protocol {
    public enum Tab { HOME, NETWORKS, DEVICES, WIRELESS, STATS, MEMBERS, EDIT, CREATE }
    public enum Op { CLOSE, TAB, CREATE, EDIT, DELETE, SELECT, DISCONNECT, SAVE, WIRELESS, DEVICE, MEMBER, FILTER }
    public static final int ROWS = 5;
    public record Action(int session, Op op, int id, String text, String secret, int arg, long value, int flags)
            implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(Identifier.fromNamespaceAndPath("fluxnetworks", "action"));
        public static final StreamCodec<FriendlyByteBuf, Action> CODEC = CustomPacketPayload.codec(Action::write, Action::new);
        public Type<Action> type() { return TYPE; }
        private Action(FriendlyByteBuf b) {
            this(b.readVarInt(), b.readEnum(Op.class), b.readVarInt(), b.readUtf(48), b.readUtf(64),
                    b.readInt(), b.readLong(), b.readVarInt());
        }
        private void write(FriendlyByteBuf b) {
            b.writeVarInt(session).writeEnum(op).writeVarInt(id).writeUtf(text,48).writeUtf(secret,64);
            b.writeInt(arg); b.writeLong(value); b.writeVarInt(flags);
        }
        @Override public String toString() { return "Action[" + op + "]"; }
    }

    public record Row(int id, String title, String detail, int color, int status) {
        Row(FriendlyByteBuf b) { this(b.readVarInt(), b.readUtf(), b.readUtf(), b.readInt(), b.readVarInt()); }
        void write(FriendlyByteBuf b) {
            b.writeVarInt(id).writeUtf(title).writeUtf(detail); b.writeInt(color); b.writeVarInt(status);
        }
    }

    public record View(int session, boolean open, Tab tab, int network, String title, int color, int role, int mode,
                       String kind, String name, long limit, int priority, int flags, int wireless,
                       List<Row> rows, int page, int total, String feedback) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Identifier.fromNamespaceAndPath("fluxnetworks", "view"));
        public static final StreamCodec<FriendlyByteBuf, View> CODEC = CustomPacketPayload.codec(View::write, View::new);
        public Type<View> type() { return TYPE; }
        private View(FriendlyByteBuf b) {
            this(b.readVarInt(), b.readBoolean(), b.readEnum(Tab.class), b.readVarInt(), b.readUtf(),
                    b.readInt(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readLong(),
                    b.readInt(), b.readVarInt(), b.readVarInt(), java.util.stream.IntStream.range(0, b.readVarInt()).mapToObj(i -> new Row(b)).toList(), b.readVarInt(), b.readVarInt(), b.readUtf());
        }
        private void write(FriendlyByteBuf b) {
            b.writeVarInt(session).writeBoolean(open); b.writeEnum(tab).writeVarInt(network).writeUtf(title);
            b.writeInt(color); b.writeVarInt(role).writeVarInt(mode).writeUtf(kind).writeUtf(name);
            b.writeLong(limit); b.writeInt(priority); b.writeVarInt(flags).writeVarInt(wireless);
            b.writeVarInt(rows.size()); rows.forEach(row -> row.write(b));
            b.writeVarInt(page).writeVarInt(total).writeUtf(feedback);
        }
    }

    public record Meter(int session, long input, long output, long stored, long capacity, long buffer,
                        int count, int micros, long flow, long energy, long[] history) implements CustomPacketPayload {
        public static final Type<Meter> TYPE = new Type<>(Identifier.fromNamespaceAndPath("fluxnetworks", "meter"));
        public static final StreamCodec<FriendlyByteBuf, Meter> CODEC = CustomPacketPayload.codec(Meter::write, Meter::new);
        public Type<Meter> type() { return TYPE; }
        public boolean sameReadings(Meter other) {
            return other != null && session == other.session && input == other.input && output == other.output
                    && stored == other.stored && capacity == other.capacity && buffer == other.buffer
                    && count == other.count && micros == other.micros && flow == other.flow && energy == other.energy
                    && java.util.Arrays.equals(history, other.history);
        }
        private Meter(FriendlyByteBuf b) {
            this(b.readVarInt(), b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readVarLong(),
                    b.readVarLong(), b.readVarInt(), b.readVarInt(), b.readLong(), b.readVarLong(), b.readLongArray());
        }
        private void write(FriendlyByteBuf b) {
            b.writeVarInt(session).writeVarLong(input).writeVarLong(output).writeVarLong(stored).writeVarLong(capacity)
                    .writeVarLong(buffer).writeVarInt(count).writeVarInt(micros);
            b.writeLong(flow); b.writeVarLong(energy).writeLongArray(history);
        }
    }
}
