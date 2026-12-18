package sonar.fluxnetworks;

import mezz.jei.api.*;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    public Identifier getPluginUid() { return FluxNetworks.id("jei"); }
    public void registerRecipes(IRecipeRegistration registration) {
        if (Config.DUST.get()) registration.addIngredientInfo(FluxNetworks.DUST.get(), Component.translatable("flux.dust"));
        registration.addIngredientInfo(FluxNetworks.TOOL.get(), Component.translatable("flux.tool"));
    }
}
