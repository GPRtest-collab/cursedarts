package dev.cursedarts.core;

import dev.cursedarts.technique.Techniques;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class TechniqueSealItem extends Item {
    private final String technique;

    public TechniqueSealItem(String technique, Properties props) {
        super(props);
        this.technique = technique;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp && Awakening.enabled(sp) && !sp.getAbilities().instabuild) {
            sp.displayClientMessage(Component.translatable("message.cursedarts.seal_disabled"), true);
        } else if (player instanceof ServerPlayer sp && Techniques.get(technique) != null) {
            CEData.of(sp).setTechnique(technique);
            sp.displayClientMessage(Component.translatable("message.cursedarts.learned",
                    Component.translatable("technique.cursedarts." + technique)), true);
            if (!sp.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
