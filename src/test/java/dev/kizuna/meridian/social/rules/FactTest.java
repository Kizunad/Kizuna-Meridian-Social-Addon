package dev.kizuna.meridian.social.rules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class FactTest {
    /** 走统一语言键的人物；每加一位就把前缀写进来。 */
    private static final List<String> VOICES = List.of("social.meridian_social.villager",
            "social.meridian_social.wandering_trader");

    @Test
    public void greetingIsGradedOthersAreNot() {
        assertEquals("p.greet.wary.1", Fact.GREET.line("p", Attitude.WARY, 0));
        assertEquals("p.greet.wary.2", Fact.GREET.line("p", Attitude.WARY, 1));
        assertEquals("p.greet.wary.1", Fact.GREET.line("p", Attitude.WARY, 2));
        assertEquals("p.farewell.3", Fact.FAREWELL.line("p", Attitude.WARY, 2));
        assertEquals("p.way.known.1", Fact.WAY_KNOWN.line("p", Attitude.KINDRED, 3));
    }

    @Test
    public void everyVoiceHasEveryLineInBothLanguages() throws IOException {
        for (String language : List.of("zh_cn", "en_us")) {
            JsonObject lang = read("/assets/meridian_social/lang/" + language + ".json");
            for (String voice : VOICES) {
                Set<String> texts = new HashSet<>();
                for (Fact fact : Fact.values()) {
                    List<Attitude> grades = fact.graded ? List.of(Attitude.values()) : List.of(Attitude.PLAIN);
                    for (Attitude grade : grades) {
                        for (int pick = 0; pick < fact.variants; pick++) {
                            String key = fact.line(voice, grade, pick);
                            assertTrue(language + " 缺 " + key, lang.has(key));
                            assertTrue(language + " 有重复的句子：" + key, texts.add(lang.get(key).getAsString()));
                        }
                    }
                }
            }
        }
    }

    private static JsonObject read(String resource) throws IOException {
        try (Reader reader = new InputStreamReader(FactTest.class.getResourceAsStream(resource), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
