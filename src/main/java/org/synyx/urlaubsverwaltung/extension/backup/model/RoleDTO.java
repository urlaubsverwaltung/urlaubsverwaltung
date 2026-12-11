package org.synyx.urlaubsverwaltung.extension.backup.model;

import org.synyx.urlaubsverwaltung.person.Role;

public enum RoleDTO {
    USER,
    DEPARTMENT_HEAD,
    SECOND_STAGE_AUTHORITY,
    BOSS,
    OFFICE,
    APPLICATION_ADD,
    APPLICATION_EDIT,
    APPLICATION_CANCEL,
    APPLICATION_CANCELLATION_REQUESTED,
    PERSON_ADD,
    SICK_NOTE_VIEW,
    SICK_NOTE_ADD,
    SICK_NOTE_EDIT,
    SICK_NOTE_CANCEL,
    SICK_NOTE_COMMENT,
    APPLICATION_REPORT_VIEW,
    SICK_NOTE_REPORT_VIEW;

    public Role toRole() {
        return Role.valueOf(this.name());
    }
}
