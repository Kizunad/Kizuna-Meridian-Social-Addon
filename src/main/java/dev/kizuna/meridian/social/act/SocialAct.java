package dev.kizuna.meridian.social.act;

import dev.kizuna.meridian.social.talk.Talk;
import net.minecraft.resources.Identifier;

/**
 * 搭话窗里的一件事（问路、交易这类）。各仓在初始化时登记，人物登记里按名字点用。
 * 按钮上的字取语言键 {@code social.act.<命名空间>.<名>}，图标取 {@code <命名空间>:textures/gui/social/act/<名>.png}。
 */
public interface SocialAct {
    Identifier id();

    /** 他此刻肯不肯做；不肯的不列在窗里，由他说的话交代。缺省：态度到了「不做」就都不肯。 */
    default boolean offered(Talk talk) {
        return talk.attitude().obliging();
    }

    /** 玩家点了。要他说话调 {@link Talk#say}，要散场调 {@link Talk#end}。 */
    void perform(Talk talk);
}
