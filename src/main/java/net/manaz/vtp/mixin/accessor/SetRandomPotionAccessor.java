package net.manaz.vtp.mixin.accessor;

import net.minecraft.core.HolderSet;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.storage.loot.functions.SetRandomPotionFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Optional;

@Mixin(SetRandomPotionFunction.class)
public interface SetRandomPotionAccessor {
    @Accessor("options") Optional<HolderSet<Potion>> vtp$getOptions();
}
