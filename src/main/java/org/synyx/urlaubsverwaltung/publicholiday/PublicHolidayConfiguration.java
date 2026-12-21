package org.synyx.urlaubsverwaltung.publicholiday;

import de.focus_shift.jollyday.core.HolidayManager;
import de.focus_shift.jollyday.core.ManagerParameters;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static java.util.stream.Collectors.toMap;

@Configuration
class PublicHolidayConfiguration {

    private static final List<String> COUNTRIES = List.of("at", "be", "bg", "ch", "de", "es", "fi", "gb", "gr", "hr", "it", "lt", "lv", "mt", "nl", "pl", "pt", "ro", "si", "us", "gg", "je", "im");

    @Bean
    Map<String, HolidayManager> holidayManagerMap() {
        return COUNTRIES.stream()
            .map(country -> HolidayManager.getInstance(ManagerParameters.create(country)))
            .collect(toMap(holidayManager -> holidayManager.getManagerParameter().getDisplayName(), Function.identity()));
    }
}
