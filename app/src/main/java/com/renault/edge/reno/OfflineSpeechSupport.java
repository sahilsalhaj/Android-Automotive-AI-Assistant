package com.renault.edge.reno;

import java.util.List;
import java.util.Locale;

final class OfflineSpeechSupport {

    static final String ENGLISH_LANGUAGE_TAG = "en-US";

    enum Availability {
        READY,
        TRY_START,
        DOWNLOADABLE,
        PENDING,
        UNAVAILABLE
    }

    private OfflineSpeechSupport() {
    }

    static Availability resolveAvailability(
            List<String> installedOnDeviceLanguages,
            List<String> supportedOnDeviceLanguages,
            List<String> pendingOnDeviceLanguages
    ) {
        if (containsEnglish(installedOnDeviceLanguages)) {
            return Availability.READY;
        }
        if (containsEnglish(supportedOnDeviceLanguages)) {
            return Availability.DOWNLOADABLE;
        }
        if (containsEnglish(pendingOnDeviceLanguages)) {
            return Availability.PENDING;
        }
        if (isNullOrEmpty(installedOnDeviceLanguages)
                && isNullOrEmpty(supportedOnDeviceLanguages)
                && isNullOrEmpty(pendingOnDeviceLanguages)) {
            return Availability.TRY_START;
        }
        return Availability.UNAVAILABLE;
    }

    static boolean containsEnglish(List<String> languageTags) {
        if (languageTags == null || languageTags.isEmpty()) {
            return false;
        }
        for (String languageTag : languageTags) {
            if (matchesEnglish(languageTag)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesEnglish(String languageTag) {
        if (languageTag == null) {
            return false;
        }
        String normalized = languageTag.trim()
                .replace('_', '-')
                .toLowerCase(Locale.US);
        if (normalized.isEmpty()) {
            return false;
        }
        return normalized.equals("en")
                || normalized.equals("en-us")
                || normalized.startsWith("en-");
    }

    private static boolean isNullOrEmpty(List<String> values) {
        return values == null || values.isEmpty();
    }
}
