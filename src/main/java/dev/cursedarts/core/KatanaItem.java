package dev.cursedarts.core;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.Level;

/** Катана: железный клинок, чуть быстрее меча. Правая кнопка с пустыми ножнами в левой руке убирает её. */
public final class KatanaItem extends SwordItem {
    public KatanaItem(Item.Properties properties) {
        super(Tiers.IRON, 3, -2.2F, properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack katana = player.getItemInHand(hand);
        ItemStack saya = player.getOffhandItem();
        if (hand != InteractionHand.MAIN_HAND || !(saya.getItem() instanceof SayaItem) || SayaItem.filled(saya)) {
            return InteractionResultHolder.pass(katana);
        }
        Weapons.sheathe(player);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
