package org.synyx.urlaubsverwaltung.department;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonExternalChangedEvent;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * An external person takes no part in absence management, so it leaves every department when it becomes external.
 */
@Component
class PersonExternalDepartmentListener {

    private final DepartmentService departmentService;
    private final PersonService personService;

    PersonExternalDepartmentListener(DepartmentService departmentService, PersonService personService) {
        this.departmentService = departmentService;
        this.personService = personService;
    }

    @EventListener
    void on(PersonExternalChangedEvent event) {
        if (event.external()) {
            personService.getPersonByID(event.personId()).ifPresent(this::leaveAllDepartments);
        }
    }

    private void leaveAllDepartments(Person person) {

        final Set<Department> departments = new LinkedHashSet<>(departmentService.getAssignedDepartmentsOfMember(person));
        departments.addAll(departmentService.getManagedDepartmentsOfDepartmentHead(person));
        departments.addAll(departmentService.getManagedDepartmentsOfSecondStageAuthority(person));

        for (Department department : departments) {
            department.setMembers(without(department.getMembers(), person));
            department.setDepartmentHeads(without(department.getDepartmentHeads(), person));
            department.setSecondStageAuthorities(without(department.getSecondStageAuthorities(), person));
            departmentService.update(department);
        }
    }

    private static List<Person> without(List<Person> persons, Person person) {
        return persons.stream()
            .filter(other -> !other.equals(person))
            .toList();
    }
}
