import { Calendar } from "./calendar";
import { HolidayService } from "./holiday-service";

/**
@export
*/
// shared with the bundles which render a calendar
// eslint-disable-next-line unicorn/no-global-object-property-assignment
globalThis.Urlaubsverwaltung = {
  Calendar: Calendar,
  HolidayService: HolidayService,
};
