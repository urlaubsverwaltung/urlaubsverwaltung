package org.synyx.urlaubsverwaltung.overtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OvertimeSettingsTest {

    @Test
    void ensureDefaultValues() {

        final OvertimeSettings settings = new OvertimeSettings();
        assertThat(settings.isOvertimeActive()).isFalse();
        assertThat(settings.isOvertimeWritePrivilegedOnly()).isFalse();
        assertThat(settings.isOvertimeReductionWithoutApplicationActive()).isTrue();
        assertThat(settings.getMaximumOvertime()).isEqualTo(100);
        assertThat(settings.getMinimumOvertime()).isEqualTo(5);
    }

    @ParameterizedTest
    @CsvSource({"true, false, true", "false, true, true", "false, false, false"})
    void ensureOvertimeReductionWithoutApplicationIsPossible(boolean reductionWithoutApplicationActive, boolean overtimeSyncActive, boolean expected) {

        final OvertimeSettings settings = new OvertimeSettings();
        settings.setOvertimeReductionWithoutApplicationActive(reductionWithoutApplicationActive);
        settings.setOvertimeSyncActive(overtimeSyncActive);

        assertThat(settings.isOvertimeReductionWithoutApplicationPossible()).isEqualTo(expected);
    }
}
