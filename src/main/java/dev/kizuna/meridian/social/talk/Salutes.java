package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.social.bridge.BodyBridge;
import dev.kizuna.meridian.social.rules.ArmRules;
import dev.kizuna.playeranimation.animation.PlayerAnimationAction;
import dev.kizuna.playeranimation.server.ServerPlayerAnimations;
import net.minecraft.server.level.ServerPlayer;

/**
 * 玩家自己那两下：搭上话时抬手打个招呼，告辞时抱一抱拳。自己第一人称看得见手，旁人看得见全身。
 * 快慢跟两臂的力气走；右臂伤了换左手；手里拿着东西的那只手不翻腕。
 * 右键那一下原版照常挥手，动画库见上身有更要紧的剪辑在播，会把那下通用的挥手让掉，不用这里管。
 */
public final class Salutes {
    private Salutes() { }

    /** 抬手打招呼。 */
    public static PlayerAnimationAction hail(ServerPlayer player) {
        ArmRules.Arms arms = BodyBridge.arms(player);
        PlayerAnimationAction action = switch (ArmRules.hail(ArmRules.leftLeads(arms),
                !player.getMainHandItem().isEmpty(), !player.getOffhandItem().isEmpty())) {
            case PLAIN -> PlayerAnimationAction.SOCIAL_HAIL;
            case OFF -> PlayerAnimationAction.SOCIAL_HAIL_OFF;
            case HELD -> PlayerAnimationAction.SOCIAL_HAIL_HELD;
            case HELD_OFF -> PlayerAnimationAction.SOCIAL_HAIL_HELD_OFF;
        };
        return play(player, action, arms);
    }

    /** 抱拳告辞。 */
    public static PlayerAnimationAction part(ServerPlayer player) {
        ArmRules.Arms arms = BodyBridge.arms(player);
        PlayerAnimationAction action = switch (ArmRules.part(ArmRules.leftLeads(arms),
                !player.getMainHandItem().isEmpty(), !player.getOffhandItem().isEmpty())) {
            case PLAIN -> PlayerAnimationAction.SOCIAL_PART;
            case OFF -> PlayerAnimationAction.SOCIAL_PART_OFF;
            case HELD -> PlayerAnimationAction.SOCIAL_PART_HELD;
            case HELD_OFF -> PlayerAnimationAction.SOCIAL_PART_HELD_OFF;
        };
        return play(player, action, arms);
    }

    private static PlayerAnimationAction play(ServerPlayer player, PlayerAnimationAction action, ArmRules.Arms arms) {
        if (player.isAlive() && !player.hasDisconnected()) {
            ServerPlayerAnimations.play(player, action, ArmRules.rate(arms));
        }
        return action;
    }
}
