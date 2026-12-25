package dev.kizuna.meridian.social.bridge;

import dev.kizuna.meridian.social.Social;
import dev.kizuna.meridian.social.place.Place;
import dev.kizuna.meridian.social.rules.Attitude;
import dev.kizuna.meridian.social.rules.Leaning;
import dev.kizuna.meridian.story.api.JianghuSites;
import dev.kizuna.meridian.story.api.StoryEncounters;
import dev.kizuna.meridian.story.fabric.MerchantStandings;
import dev.kizuna.meridian.story.server.MerchantStanding;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * 和剧情的接头只在这一个类里：品德、声望怎么折成态度问剧情的声望价码规则；玩家正谈着时剧情的访客先不来。
 * 以后剧情要把自己的选项画进搭话窗，这一段会挪到剧情那边去登记，本仓别的包不直接碰剧情。
 */
public final class StoryBridge {
    private StoryBridge() { }

    public static void register() {
        Social.standing((player, mob, person) ->
                attitude(MerchantStandings.judge(player, leaning(person.leaning())).tone()));
        StoryEncounters.occupying(Social::talking);
        Social.places(StoryBridge::sites);
    }

    /** 江湖布局里立了路标的几处：起点村和已经盖好的据点。没盖的那里还什么都没有，不指。 */
    private static List<Place> sites(ServerLevel level, BlockPos near) {
        if (level.dimension() != Level.OVERWORLD) {
            return List.of();
        }
        return JianghuSites.of(level).map(layout -> layout.sites().stream()
                .filter(site -> site.built() || site.key().equals(JianghuSites.START))
                .map(site -> new Place("meridian_story:" + site.key(), Component.literal(site.name()), site.anchor()))
                .toList()).orElse(List.of());
    }

    private static MerchantStanding.Leaning leaning(Leaning leaning) {
        return switch (leaning) {
            case UPRIGHT -> MerchantStanding.Leaning.UPRIGHT;
            case NEUTRAL -> MerchantStanding.Leaning.NEUTRAL;
            case CROOKED -> MerchantStanding.Leaning.CROOKED;
        };
    }

    private static Attitude attitude(MerchantStanding.Tone tone) {
        return switch (tone) {
            case KINDRED -> Attitude.KINDRED;
            case WARM -> Attitude.WARM;
            case PLAIN -> Attitude.PLAIN;
            case WARY -> Attitude.WARY;
            case REFUSE -> Attitude.REFUSE;
        };
    }
}
