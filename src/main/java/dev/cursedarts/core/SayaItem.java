package dev.cursedarts.core;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Ножны. Убранная катана целиком хранится в NBT, прочность и чары не теряются. */
public final class SayaItem extends Item {
    public static final String KATANA = "Katana";

    public SayaItem(Item.Properties properties) {
        super(properties);
    }

    public static boolean filled(ItemStack saya) {
        return saya.getTag() != null && saya.getTag().contains(KATANA);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack saya = player.getItemInHand(hand);
        if (hand != InteractionHand.OFF_HAND || !player.getMainHandItem().isEmpty() || !filled(saya)) {
            return InteractionResultHolder.pass(saya);
        }
        Weapons.draw(player);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
