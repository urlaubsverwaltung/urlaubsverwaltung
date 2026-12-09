package org.synyx.urlaubsverwaltung.extension.sicknote;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCreatedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createPerson;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createSickNote;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.ACTIVE;

@ExtendWith(MockitoExtension.class)
class SickNoteEventRepublisherTest {

    private SickNoteEventRepublisher sut;

    @Mock
    private SickNoteService sickNoteService;
    @Mock
    private SickNoteEventHandlerExtension sickNoteEventHandlerExtension;

    @BeforeEach
    void setUp() {
        sut = new SickNoteEventRepublisher(sickNoteService, sickNoteEventHandlerExtension);
    }

    @Test
    void republishesTheActiveSickNotesOfThePerson() {
        final Person person = createPerson("muster");
        final SickNote sickNote = createSickNote(person);
        when(sickNoteService.getForStatesAndPerson(List.of(ACTIVE), List.of(person))).thenReturn(List.of(sickNote));

        sut.republishEvents(person);

        final ArgumentCaptor<SickNoteCreatedEvent> captor = ArgumentCaptor.forClass(SickNoteCreatedEvent.class);
        verify(sickNoteEventHandlerExtension).on(captor.capture());
        assertThat(captor.getValue().sickNote()).isSameAs(sickNote);
    }
}
