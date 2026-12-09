package org.synyx.urlaubsverwaltung.extension.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationAllowedEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.person.Person;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createPerson;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;

@ExtendWith(MockitoExtension.class)
class ApplicationEventRepublisherTest {

    private ApplicationEventRepublisher sut;

    @Mock
    private ApplicationService applicationService;
    @Mock
    private ApplicationEventHandlerExtension applicationEventHandlerExtension;

    @BeforeEach
    void setUp() {
        sut = new ApplicationEventRepublisher(applicationService, applicationEventHandlerExtension);
    }

    @Test
    void republishesTheAllowedApplicationsOfThePerson() {
        final Person person = createPerson("muster");
        final Application application = new Application();
        application.setPerson(person);
        when(applicationService.getForStatesAndPerson(List.of(ALLOWED), List.of(person))).thenReturn(List.of(application));

        sut.republishEvents(person);

        final ArgumentCaptor<ApplicationAllowedEvent> captor = ArgumentCaptor.forClass(ApplicationAllowedEvent.class);
        verify(applicationEventHandlerExtension).on(captor.capture());
        assertThat(captor.getValue().application()).isSameAs(application);
    }
}
