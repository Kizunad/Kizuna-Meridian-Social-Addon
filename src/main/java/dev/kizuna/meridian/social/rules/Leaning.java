package dev.kizuna.meridian.social.rules;

import java.util.Arrays;
import java.util.Optional;

/** 品性：正派的看重品德高的人，邪派的反过来，中立的不怎么在乎。怎么折成态度由登记的声望来源定。 */
public enum Leaning {
    UPRIGHT("upright"), NEUTRAL("neutral"), CROOKED("crooked");

    public final String key;

    Leaning(String key) {
        this.key = key;
    }

    public static Optional<Leaning> of(String key) {
        return Arrays.stream(values()).filter(leaning -> leaning.key.equals(key)).findFirst();
    }
}
