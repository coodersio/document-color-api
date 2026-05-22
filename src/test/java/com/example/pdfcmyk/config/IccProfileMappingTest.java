package com.example.pdfcmyk.config;

import com.example.pdfcmyk.service.IccProfileManager;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IccProfileMappingTest {

    private static final List<String> PUBLIC_PROFILE_KEYS = List.of(
            "fogra51",
            "fogra39",
            "fogra59",
            "iso-coated-v2-300",
            "coated-fogra39",
            "us-web-coated",
            "japan-color-2011",
            "japan-color",
            "japan-color-2003-web",
            "japan-color-2001-uncoated",
            "japan-color-2002-newspaper",
            "pso-coated-v3",
            "eci-cmyk-v2"
    );

    @Test
    void publicIccKeysResolveInProcessingConfig() {
        for (String key : PUBLIC_PROFILE_KEYS) {
            PdfProcessingConfig config = new PdfProcessingConfig("cmyk", "none", key);

            assertNotNull(config.getIccProfile(), "profile should resolve for " + key);
            assertTrue(Files.isRegularFile(Paths.get(config.getIccProfile().getFilePath())),
                    "profile file should exist for " + key);
        }
    }

    @Test
    void publicIccKeysResolveInProfileManager() {
        IccProfileManager manager = new IccProfileManager();

        for (String key : PUBLIC_PROFILE_KEYS) {
            String profilePath = manager.getIccProfilePath(key);

            assertNotNull(profilePath, "profile manager should resolve " + key);
            assertTrue(Files.isRegularFile(Paths.get(profilePath)),
                    "profile manager file should exist for " + key);
        }
    }
}
