const conditions: [number, string][] = [[0,"Clear"],[2,"Partly cloudy"],[3,"Cloudy"],[48,"Fog"],[57,"Drizzle"],[67,"Rain"],[77,"Snow"],[82,"Showers"],[86,"Snow showers"],[99,"Storms"]];
const condition = (code: number) => !Number.isFinite(code) ? "—" : conditions.find(([max]) => code <= max)?.[1] ?? "—";

export function forecastURL(latitude: number, longitude: number) {
  return "https://api.open-meteo.com/v1/forecast?" + new URLSearchParams({
    latitude: String(latitude), longitude: String(longitude), timezone:"auto", forecast_days:"7",
    temperature_unit:"fahrenheit", wind_speed_unit:"mph",
    current:"temperature_2m,weather_code,apparent_temperature,relative_humidity_2m,wind_speed_10m,is_day",
    hourly:"temperature_2m,weather_code,precipitation_probability,is_day",
    daily:"weather_code,temperature_2m_min,temperature_2m_max,precipitation_probability_max"
  });
}

type Series = { time:string[]; weather_code:number[] };
type Conditions = {time:string; temperature_2m:number; weather_code:number; is_day:number;
  apparent_temperature:number; relative_humidity_2m:number; wind_speed_10m:number};
function rounded(value: unknown, unit: string) {
  return typeof value === "number" && Number.isFinite(value) ? Math.round(value) + unit : "—";
}
export function forecast({current:c, hourly:h, daily:d}: {
  current: Conditions;
  hourly: Series & {temperature_2m:number[]; precipitation_probability:number[]; is_day:number[]};
  daily: Series & {temperature_2m_min:number[]; temperature_2m_max:number[]; precipitation_probability_max:number[]};
}) {
  if (!Number.isFinite(c.temperature_2m) || !Number.isFinite(c.weather_code) || !c.time ||
      !h.time.length || !d.time.length) throw Error("Incomplete weather data");
  // Open-Meteo returns local wall times for the selected town, which may differ from the tablet.
  return {
    temperature: Math.round(c.temperature_2m), condition: condition(c.weather_code), day: !!c.is_day,
    feels: rounded(c.apparent_temperature,"°"), humidity: rounded(c.relative_humidity_2m,"%"),
    wind: rounded(c.wind_speed_10m," mph"), time: c.time,
    hours: h.time.flatMap((time,i) => time > c.time ? [{
      time, temp:rounded(h.temperature_2m[i],"°"), rain:rounded(h.precipitation_probability[i],"%"),
      condition:condition(h.weather_code[i]!), day:!!h.is_day[i]
    }] : []).slice(0,8),
    days: d.time.map((date,i) => ({
      date, condition:condition(d.weather_code[i]!), rain:rounded(d.precipitation_probability_max[i],"%"),
      low:rounded(d.temperature_2m_min[i],"°"), high:rounded(d.temperature_2m_max[i],"°")
    }))
  };
}
