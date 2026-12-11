package org.synyx.urlaubsverwaltung.person;

import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import org.hibernate.annotations.BatchSize;
import org.synyx.urlaubsverwaltung.tenancy.tenant.AbstractTenantAwareEntity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Objects;
import java.util.stream.Stream;

import static jakarta.persistence.EnumType.STRING;
import static jakarta.persistence.FetchType.EAGER;
import static jakarta.persistence.GenerationType.SEQUENCE;
import static java.util.Collections.emptyList;
import static java.util.Collections.unmodifiableCollection;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.person.Role.departmentRoles;
import static org.synyx.urlaubsverwaltung.person.Role.privilegedRoles;

/**
 * This class describes a person.
 */
@Entity
@BatchSize(size = 500)
public class Person extends AbstractTenantAwareEntity {

    @Id
    @Column(name = "id", unique = true, nullable = false, updatable = false)
    @GeneratedValue(strategy = SEQUENCE, generator = "person_generator")
    @SequenceGenerator(name = "person_generator", sequenceName = "person_id_seq", allocationSize = 1)
    private Long id;

    @Column(nullable = false)
    private String username;
    @Column(nullable = false)
    private String lastName;
    @Column(nullable = false)
    private String firstName;
    private String email;

    /**
     * Whether the identity provider has verified the {@linkplain #email}. {@code null} means unknown.
     */
    private Boolean emailVerified;

    @Column(nullable = false)
    private Instant createdAt;

    /**
     * An external person does not belong to the company and takes no part in absence management.
     */
    @Column(nullable = false)
    private boolean external;

    @ElementCollection(fetch = EAGER)
    @Enumerated(STRING)
    @BatchSize(size = 500)
    private Collection<Role> permissions;

    @ElementCollection(fetch = EAGER)
    @Enumerated(STRING)
    @BatchSize(size = 500)
    private Collection<MailNotification> notifications;

    public Person() {
        /* OK */
    }

    public Person(String username, String lastName, String firstName, String email) {
        this.username = username;
        this.lastName = lastName;
        this.firstName = firstName;
        this.email = email;
    }

    public Long getId() {
        return id;
    }

    public PersonId getIdAsPersonId() {
        return new PersonId(id);
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Boolean getEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(Boolean emailVerified) {
        this.emailVerified = emailVerified;
    }

    /**
     * @return {@code true} if the identity provider explicitly states that the email address is not verified,
     * {@code false} if it is verified or unknown.
     */
    public boolean isEmailUnverified() {
        return Boolean.FALSE.equals(emailVerified);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    /**
     * @param permissions to set, the given collection is copied into a mutable one because hibernate
     *                    has to be able to modify it while merging a managed {@linkplain Person}
     */
    public void setPermissions(Collection<Role> permissions) {
        this.permissions = permissions == null ? new ArrayList<>() : new ArrayList<>(permissions);
    }

    public boolean isExternal() {
        return external;
    }

    public void setExternal(boolean external) {
        this.external = external;
    }

    public Collection<Role> getPermissions() {
        if (permissions == null) {
            return emptyList();
        }

        return unmodifiableCollection(permissions);
    }

    public boolean hasRole(final Role role) {
        return hasAnyRole(role);
    }

    public boolean hasAnyRole(final Role... role) {
        return Stream.of(role).anyMatch(getPermissions()::contains);
    }

    public boolean isActive() {
        return hasRole(USER);
    }

    public boolean isInactive() {
        return !isActive();
    }

    /**
     * @return whether the person takes part in absence management: is active and not external
     */
    public boolean takesPartInAbsenceManagement() {
        return isActive() && !isExternal();
    }

    public boolean isPrivileged() {
        return getPermissions().stream()
            .anyMatch(role -> privilegedRoles().contains(role));
    }

    public boolean isDepartmentPrivileged() {
        return getPermissions().stream()
            .anyMatch(role -> departmentRoles().contains(role));
    }

    public Collection<MailNotification> getNotifications() {
        if (notifications == null) {
            return emptyList();
        }

        return unmodifiableCollection(notifications);
    }

    /**
     * @param notifications to set, the given collection is copied into a mutable one because hibernate
     *                      has to be able to modify it while merging a managed {@linkplain Person}
     */
    public void setNotifications(Collection<MailNotification> notifications) {
        this.notifications = notifications == null ? new ArrayList<>() : new ArrayList<>(notifications);
    }

    public boolean hasNotificationType(final MailNotification notification) {
        return getNotifications().stream()
            .anyMatch(element -> element.equals(notification));
    }

    public String getNiceName() {

        final StringBuilder builder = new StringBuilder();
        if (hasText(this.firstName)) {
            builder.append(this.firstName);
            builder.append(" ");
        }
        if (hasText(this.lastName)) {
            builder.append(this.lastName);
        }

        final String niceName = builder.toString().strip();
        if (!hasText(niceName)) {
            return "---";
        }

        return niceName;
    }

    public String getGravatarURL() {
        if (hasText(this.email)) {
            return GravatarUtil.createImgURL(this.email);
        }

        return "";
    }

    public String getInitials() {

        final String name = getNiceName().strip();

        final int idxLastWhitespace = name.lastIndexOf(' ');
        if (idxLastWhitespace == -1) {
            return name.substring(0, 1).toUpperCase();
        }

        return (name.charAt(0) + name.substring(idxLastWhitespace + 1, idxLastWhitespace + 2)).toUpperCase();
    }

    @Override
    public String toString() {
        return "Person{id='" + getId() + "'}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final Person that = (Person) o;
        return null != this.getId() && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
