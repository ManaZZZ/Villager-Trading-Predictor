package net.manaz.vtp.mixin.accessor;

import net.minecraft.core.HolderSet;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantWithLevelsFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Optional;

@Mixin(EnchantWithLevelsFunction.class)
public interface EnchantWithLevelsAccessor {
    @Accessor("levels") Holder<ContextIntProvider> vtp$getLevels();
    @Accessor("options") Optional<HolderSet<Enchantment>> vtp$getOptions();
    @Accessor("includeAdditionalCostComponent") boolean vtp$includeCost();
}
