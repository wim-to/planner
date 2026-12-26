// The weather of an opened event, project time or planned routine: one quiet line with an icon, the
// temperature, the chance of rain and the place (docs/planner-spec.md, "Weather"; the rules are in lib/weather.js).
// Without an answer there is no line at all. Android: ui/components/WeatherLine.kt.
import { useEffect, useState } from 'react';
import {
  WeatherCloudy20Regular,
  WeatherFog20Regular,
  WeatherMoon20Regular,
  WeatherPartlyCloudyDay20Regular,
  WeatherPartlyCloudyNight20Regular,
  WeatherRain20Regular,
  WeatherSnow20Regular,
  WeatherSunny20Regular,
  WeatherThunderstorm20Regular,
} from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { weatherQuery } from '../lib/weather.js';
import { useT } from './ui.jsx';

/** The day's and the night's icon of each kind (worker/src/weather.js, kindOf). */
const ICONS = {
  clear: [WeatherSunny20Regular, WeatherMoon20Regular],
  partly: [WeatherPartlyCloudyDay20Regular, WeatherPartlyCloudyNight20Regular],
  cloudy: [WeatherCloudy20Regular],
  fog: [WeatherFog20Regular],
  rain: [WeatherRain20Regular],
  snow: [WeatherSnow20Regular],
  storm: [WeatherThunderstorm20Regular],
};

/** While a time or place is being changed: wait this long before asking again. */
const SETTLE_MS = 1000;

/** `item`: {start, end, allDay?, location?}, or null for no weather. */
export function WeatherLine({ item }) {
  const t = useT();
  const home = useStore((s) => s.settings.home);
  const now = useStore((s) => s.now);
  const query = item ? weatherQuery(item, home, new Date(now)) : null;
  const key = query ? JSON.stringify(query) : '';
  // The answer with the question it belongs to: never the weather of the time or place before a change.
  const [answer, setAnswer] = useState(null);
  const [first] = useState(key);
  useEffect(() => {
    if (!key) return undefined;
    let live = true;
    const timer = setTimeout(async () => {
      const weather = await useStore.getState().weatherApi()?.get(JSON.parse(key));
      if (live) setAnswer({ key, weather });
    }, key === first ? 0 : SETTLE_MS);
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [key, first]);
  const w = key && answer && answer.key === key ? answer.weather : null;
  const icons = w && ICONS[w.kind];
  if (!icons) return null;
  const Icon = (!w.day && icons[1]) || icons[0];
  const text = [`${w.temp}°`, Number.isFinite(w.rain) ? t(w.kind === 'snow' ? 'weather.snowChance' : 'weather.rainChance', { p: w.rain }) : '', w.place].filter(Boolean).join(' · ');
  return (
    <div className="weather-line">
      <span className="field-icon" role="img" aria-label={t(`weather.${w.kind}`)}>
        <Icon />
      </span>
      <span className="grow">{text}</span>
      {/* Open-Meteo's licence (CC BY 4.0) asks for its name with a link beside the data. */}
      <button type="button" className="weather-credit" onClick={() => useStore.getState().platform.openExternal('https://open-meteo.com/')}>
        Open-Meteo
      </button>
    </div>
  );
}
