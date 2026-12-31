export interface Video { id: string; title: string; length: string }
const v = (id: string, title: string, length: string): Video => ({ id, title, length });
export const GROUPS: { name: string; videos: Video[] }[] = [
  { name: "Forests", videos: [
    v("IBy51v_FYZk", "Hoh Rainforest", "2 hr"),
    v("hpJ5oWd7QnA", "Redwood forest", "1 hr 5 min"),
    v("PyFN_FYwqvc", "British Columbia forest", "3 hr 4 min"),
    v("e04zAMupq7E", "North Cascades in autumn", "5 hr 12 min"),
    v("W5OVy4jppeU", "Eagle Creek waterfalls", "3 hr 40 min"),
    v("RHycI27FelE", "Silver Falls, Oregon", "8 hr 22 min"),
  ] },
  { name: "Cities", videos: [
    v("bCwUwTcvT2M", "Paris", "2 hr 46 min"),
    v("0nTO4zSEpOs", "Tokyo at night", "1 hr 48 min"),
    v("_-yYi7Cp4uQ", "New York, 5th Avenue", "3 hr 37 min"),
    v("cH1E97JIyUo", "Rome", "3 hr 37 min"),
    v("8WlUiln-VeY", "London", "4 hr 44 min"),
    v("2BfHMnDOteA", "Venice", "3 hr 56 min"),
  ] },
  { name: "Beaches", videos: [
    v("RvZFYE5jo1M", "Bora Bora", "1 hr 7 min"),
    v("qttqtOqWbAs", "Ka'anapali Beach, Maui", "1 hr 6 min"),
    v("wz_ItcoR0-c", "Pacific Beach, San Diego", "1 hr 5 min"),
    v("_CByPcZ1Ebw", "Huntington Beach", "1 hr 5 min"),
    v("Xotkh_a01Ik", "Railay Beach, Thailand", "1 hr 29 min"),
    v("RfVZMCCeAzI", "Koh Kood, Thailand", "1 hr 22 min"),
  ] },
  { name: "Mountains", videos: [
    v("sX7djuP3mbg", "Mount Rainier wildflowers", "1 hr 38 min"),
    v("Qj0TbRiRjFE", "Lauterbrunnen, Switzerland", "1 hr 48 min"),
    v("t7LMCZc3UEw", "Grindelwald, Switzerland", "1 hr 12 min"),
    v("vBIehTJvJ9Q", "Dolomites, Italy", "54 min"),
    v("xETUkHustpQ", "Mont Blanc", "57 min"),
    v("s_9Z1jATW84", "Zion Riverside Walk", "54 min"),
  ] },
  { name: "Snow & rain", videos: [
    v("a_oqcg0hvpo", "Snowy forest", "3 hr 43 min"),
    v("OIQwYWRlXOY", "Winter trails, Canada", "9 hr 6 min"),
    v("LaCTei5tbv8", "Tyresta in snow, Sweden", "1 hr 7 min"),
    v("1RrH3YrAMZw", "Tokyo in the rain", "1 hr"),
    v("GbX36eoDg0g", "Kyoto midnight rain", "1 hr 8 min"),
    v("2y2Z06hVmWE", "Shibuya rainy night", "2 hr 9 min"),
  ] },
];
