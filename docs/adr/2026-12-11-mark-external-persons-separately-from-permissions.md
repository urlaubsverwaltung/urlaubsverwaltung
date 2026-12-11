---
status: proposed
date: 2026-12-11
author: honnel
---

# Mark external persons with a property of their own, separate from their permissions

## Decision

We will mark a person as external with a property of its own, independent of its permissions:

- Office sets it in the permissions form with a checkbox "External" in the status next to "Inactive" and "User". New
  persons are internal. The property is stored with the person and included in backup and restore, not
  in the REST API.
- An external person holds no permission besides `USER` except absence reporting; the permissions form rejects any
  other with a message at the field. No permission besides `USER` is allowed as well.
- An external person takes no part in absence management. It appears in no list, search, selection, absence
  overview, department, statistic, overview, CSV export, company closure, turn of the year, reminder or count, and
  not in the person and sick note lists of the REST API. It receives no mails about other persons.
- Becoming external ends the person's active period, becoming internal starts a new one. A person that is external
  now appears in no statistic or report, not even for periods in which it was internal. Nothing is deleted: it
  appears again once it becomes internal.
- Office and boss find external persons, including deactivated ones, on a page of their own, reached from the person
  group menu of the person list. A reactivated external person stays external.
- An external person sees nothing of its own and starts on the absences overview of the company, or on a page saying
  that no permission is assigned yet.
- For internal persons nothing changes: absence reporting stays a permission that can be combined with others.

## Context

- Payroll staff, often an external tax advisor, need to view and export the absences and sick days of all persons,
  read-only. The permission "Absence reporting" grants exactly that, and can be combined with other permissions.
- Every person takes part in absence management: it gets a holiday account and a working time when it is created,
  and appears in lists, statistics, exports, company closures and mails.
- Signing in requires `USER`, and "active person" means "has `USER`" throughout the code, so an external login is an
  active person unless something else excludes it.
- Internal payroll staff need the same permission and are employees with absences of their own.
- About 50 places fetch persons; most go through a few central queries of active persons and the persons of a
  reporting period. Department member lists go their own way.
- Decision criteria:
  - An external person never shows up where the company's employees are listed or counted.
  - Internal persons with the permission stay normal employees.
  - Office sets it up in one place, without manual workarounds.

## Options

1. (SELECTED) A property "external": a status of the person, independent of its permissions.
2. The permission makes an external person: holding absence reporting excludes the person everywhere, and the
   permission cannot be combined with others.
3. Do nothing: the person is a normal active person, Office works around the side effects by hand (holiday
   entitlement 0, exceptions from company closures).

## Consequences

**Option 1 (SELECTED): A property "external"**

- Selected because internal payroll staff keep the permission as an addition to their normal role, while external
  persons are kept out of the company's lists and counts.
- Selected despite a new column with a migration, and the backup having to carry it.
- Selected despite a second notion next to the permissions, which the permissions form keeps consistent by allowing
  only absence reporting for external persons.

**Option 2: The permission makes an external person**

- Rejected because internal payroll staff could not use the permission without disappearing from all lists, and the
  permission would carry a second meaning.

**Option 3: Do nothing**

- Rejected because the external person shows up in lists, statistics and counts of the company and gets company
  closure applications and reminders, and Office has to repeat the workarounds for every closure.

## Advice

Asked: nobody.

Not recorded.
