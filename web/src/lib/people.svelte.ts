// Who uses this tablet, and who is using it now. Everything a person changes or records is
// kept under their own key.
export interface Person { id: string; name: string; avatar?: string; photo?: string }

const query = new URLSearchParams(location.search);
export const demo = query.has("demo");
/** The first person, whose things were here before there were profiles. */
const FIRST = "me";

function stored(): { list: Person[]; current: string } {
  if (demo) return { list: [{ id: FIRST, name: "Alex", avatar: "art:astro" }, { id: "p2", name: "Sam", avatar: "art:comet" }, { id: "p3", name: "Jo" }], current: FIRST };
  try {
    const kept = JSON.parse(localStorage.getItem("people") ?? "null");
    if (kept?.list?.length) return { list: kept.list, current: kept.list.some((p: Person) => p.id === kept.current) ? kept.current : kept.list[0].id };
  } catch { /* start again with one person */ }
  return { list: [{ id: FIRST, name: "Me" }], current: FIRST };
}
export const people = $state({ ...stored(), choosing: query.has("people") });
/** Tells the companion sync that there is something new. */
export const changed = () => window.dispatchEvent(new Event("dash-changed"));
export const keepPeople = () => { if (!demo) localStorage.setItem("people", JSON.stringify({ list: people.list, current: people.current })); changed(); };
export const me = () => people.list.find((p) => p.id === people.current) ?? people.list[0]!;
/** Where one person's things are kept. */
export const keyFor = (what: string, person = people.current) => (person === FIRST ? what : `${what}.${person}`);
