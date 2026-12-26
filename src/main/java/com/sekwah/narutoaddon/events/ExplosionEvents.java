package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.FleshRuptureAbility;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.RasenshurikenJutsuEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TailedBallEntity;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.MobArts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps a blast away from its own side.
 *
 * <p>A clone made out of a paper bomb is meant to be thrown at the enemy, not to blow the caster off
 * their feet, and a clone wall should not take itself out. Everything that counts as an ally of the
 * clone (its caster and the caster's other clones) is dropped from the blast, which also spares them
 * the knockback.</p>
 *
 * <p>The storm of blasts a rasenshuriken sets off over whoever it caught gets the same treatment,
 * for the same reason: it is thrown into a fight the caster is standing next to, and the disc is a
 * bigger explosion than anything else in the mod. Only the caster's own side is spared - whoever is
 * being held in the middle of it very much is not.</p>
 *
 * <p>A chakra orb (Tenseigan Orb Shot, Six Paths orb launch) spawns at arm's length and detonates
 * where it lands, so a shot at something standing next to the caster used to hurt the caster with
 * the same blast they had just created.</p>
 *
 * <p>A caster inside their own flesh-rupture blast window ({@link FleshRuptureAbility#BLAST_UNTIL})
 * gets the same treatment: the caster and their side are dropped from the blast they set off.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ExplosionEvents {

    @SubscribeEvent
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        Entity source = event.getExplosion().getDirectSourceEntity();
        if (source instanceof ShadowCloneEntity clone && clone.isExplosive()) {
            event.getAffectedEntities().removeIf(clone::isAlliedTo);
        } else if (source instanceof Mob mobClone && MobArts.isMobClone(mobClone)) {
            event.getAffectedEntities().removeIf(entity -> MobArts.isCloneAlliedTo(mobClone, entity));
        } else if (source instanceof RasenshurikenJutsuEntity disc) {
            Entity owner = disc.getOwner();
            if (owner != null) {
                event.getAffectedEntities().removeIf(entity -> Friends.isOwnSide(owner, entity));
            }
        } else if (source instanceof TailedBallEntity bomb) {
            Entity owner = bomb.getOwner();
            if (owner != null) {
                event.getAffectedEntities().removeIf(entity -> Friends.isOwnSide(owner, entity));
            }
        } else if (source instanceof ChakraOrbEntity orb) {
            // A Truth-Seeking sphere (Tenseigan Orb Shot, Six Paths orb launch) is thrown from arm's
            // length: any blast close to the caster used to put them inside the vanilla explosion
            // they had just created, on top of the manual damage sphere that already skips friends.
            Entity owner = orb.getOwner();
            if (owner != null) {
                event.getAffectedEntities().removeIf(entity -> Friends.isOwnSide(owner, entity));
            }
        } else if (source instanceof Player caster
                && caster.getPersistentData().getLong(FleshRuptureAbility.BLAST_UNTIL)
                        >= caster.level().getGameTime()) {
            event.getAffectedEntities().removeIf(entity -> entity == caster
                    || Friends.isOwnSide(caster, entity));
        }
    }
}
