package sonar.fluxnetworks;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record Settings(int network, String name, long limit, int priority, boolean unlimited, boolean surge) {
    public static final Codec<Settings> CODEC = RecordCodecBuilder.create(b -> b.group(
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("network").forGetter(Settings::network),
            Codec.sizeLimitedString(48).fieldOf("name").forGetter(Settings::name),
            net.minecraft.util.ExtraCodecs.NON_NEGATIVE_LONG.fieldOf("limit").forGetter(Settings::limit),
            Codec.intRange(-9999, 9999).fieldOf("priority").forGetter(Settings::priority),
            Codec.BOOL.fieldOf("unlimited").forGetter(Settings::unlimited),
            Codec.BOOL.fieldOf("surge").forGetter(Settings::surge)
    ).apply(b, Settings::new));

    public Settings withNetwork(int id) {
        return new Settings(id, name, limit, priority, unlimited, surge);
    }
}
