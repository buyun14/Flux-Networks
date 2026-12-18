package sonar.fluxnetworks;

import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

record DeviceRecipe(CraftingRecipe base) implements CraftingRecipe {
    static final RecipeSerializer<DeviceRecipe> UPGRADE = wrap(ShapedRecipe.SERIALIZER, ShapedRecipe.class);
    static final RecipeSerializer<DeviceRecipe> WIPE = wrap(ShapelessRecipe.SERIALIZER, ShapelessRecipe.class);

    private static <T extends CraftingRecipe> RecipeSerializer<DeviceRecipe> wrap(RecipeSerializer<T> s, Class<T> type) {
        return new RecipeSerializer<>(s.codec().xmap(DeviceRecipe::new, r -> type.cast(r.base)),
                s.streamCodec().map(DeviceRecipe::new, r -> type.cast(r.base)));
    }

    public boolean matches(CraftingInput input, Level level) {
        return base.matches(input, level) && (base instanceof ShapedRecipe ||
                input.items().stream().anyMatch(s -> s.has(FluxNetworks.SETTINGS.get())));
    }

    public ItemStack assemble(CraftingInput input) {
        ItemStack output = base.assemble(input);
        long total = 0;
        for (ItemStack item : input.items()) {
            long energy = item.getOrDefault(FluxNetworks.ENERGY.get(), 0L);
            if (Long.MAX_VALUE - total < energy) return ItemStack.EMPTY;
            total += energy;
            if (base instanceof ShapedRecipe && !output.has(FluxNetworks.SETTINGS.get())) {
                output.copyFrom(item, FluxNetworks.SETTINGS.get());
            }
        }
        if (total > 0) output.set(FluxNetworks.ENERGY.get(), total);
        return output;
    }

    public RecipeSerializer<DeviceRecipe> getSerializer() { return base instanceof ShapedRecipe ? UPGRADE : WIPE; }
    public List<RecipeDisplay> display() { return base.display(); }
    public PlacementInfo placementInfo() { return base.placementInfo(); }
    public CraftingBookCategory category() { return base.category(); }
    public boolean showNotification() { return base.showNotification(); }
    public String group() { return base.group(); }
}
