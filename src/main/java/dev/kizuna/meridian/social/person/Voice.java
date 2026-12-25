package dev.kizuna.meridian.social.person;

import dev.kizuna.meridian.social.rules.Attitude;
import dev.kizuna.meridian.social.rules.Fact;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 一位人物怎么说话：哪一类话、对着什么态度的人，给出这一句。 */
@FunctionalInterface
public interface Voice {
    /** 这类话他没有可说的：不出气泡、不进窗，只做手势。 */
    Component SILENT = Component.empty();

    /**
     * @param speaker  说话的这个人；同一位人物登记给好几个人用时（路人各有各的行当），从他身上认是哪一个
     * @param listener 对着说的玩家；称呼要看来客是谁的从他身上读
     * @param pick     任意非负数，同一类话备了几句就按它轮
     * @param args     填进句子里的几段；指路的那句依次是远近、那一处的名字、方位，别的句子没有
     */
    Component line(Mob speaker, ServerPlayer listener, Fact fact, Attitude attitude, int pick, Object... args);

    /** 按统一的语言键取句：{@code <前缀>.<类>[.<态度>].<第几句>}，每类要备齐 {@link Fact#variants} 句。 */
    static Voice keyed(String prefix) {
        return (speaker, listener, fact, attitude, pick, args) ->
                Component.translatable(fact.line(prefix, attitude, pick), args);
    }
}
