package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.rules.Attitude;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 声望来源：凭这名玩家的名声，这位人物给哪一档态度。性格、亮兵器、打过他这些不在这里算。 */
@FunctionalInterface
public interface Standing {
    Attitude regard(ServerPlayer player, Mob mob, Person person);
}
