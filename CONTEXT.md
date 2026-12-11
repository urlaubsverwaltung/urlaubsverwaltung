# Urlaubsverwaltung

Manages the absences of a company's employees: applications for leave, sick notes, overtime and holiday accounts.

## Language

**Person** (Person):
Anyone who can sign in. Every person except an external person takes part in absence management with a holiday
account and a working time.
_Avoid_: User, account, employee (as a synonym for person)

**Active person** (aktive Person):
A person with the `USER` role, i.e. active today.
_Avoid_: Enabled user

**Active period** (aktiver Zeitraum):
A span of time in which a person was active. Statistics and exports of a period cover every person with an active
period in it, including persons who left since.
_Avoid_: Employment period, membership

**Role** (Rolle):
A broad set of rights that comes with responsibility for others, e.g. approving applications: Boss, Office,
department head, second stage authority.
_Avoid_: Privilege

**Permission** (Berechtigung):
A narrow right added to an active person on top of `USER`, e.g. maintaining sick notes.
_Avoid_: Role (for these narrow rights)

**Absence reporting** (Auswertung von Abwesenheiten):
The permission to view and export the absences and sick days of all persons, read-only.
_Avoid_: Tax advisor access, payroll access, Steuerberater-Zugang

**External person** (externe Person):
A person marked as external. Does not belong to the company and takes no part in absence management: appears in no
list, statistic, department or count, has no absences of its own and holds no permission except absence reporting.
_Avoid_: Guest, external user, invisible user
