import "../js/common";
import "../components/nav-tabs";
import { navigate } from "../js/navigate";

// called by onclick handlers of the templates
// eslint-disable-next-line unicorn/no-global-object-property-assignment
globalThis.navigate = navigate;
