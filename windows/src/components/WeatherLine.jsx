// The weather of an opened event, project time or planned routine (docs/planner-spec.md, "Weather"; the
// rules are in lib/weather.js): an icon, the temperature and the chance of rain beside the day it is for,
// with Open-Meteo's name as a link, as its licence asks (CC BY 4.0). Without an answer there is nothing. Android: ui/components/WeatherLine.kt.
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

const OPEN_METEO = 'https://open-meteo.com/';

/** While a time or place is being changed: wait this long before asking again. */
const SETTLE_MS = 1000;

/** The weather beside a day's label. `item`: {start, end, allDay?, location?}, or null for none. */
export function WeatherTag({ item }) {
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
  if (!w || !ICONS[w.kind]) return null;
  const icons = ICONS[w.kind];
  const Icon = (!w.day && icons[1]) || icons[0];
  const rain = Number.isFinite(w.rain);
  // Short on screen; the words, with the place it is for, are its name for a screen reader and on hover.
  const words = [t(`weather.${w.kind}`), `${w.temp}°`, rain && t(w.kind === 'snow' ? 'weather.snowChance' : 'weather.rainChance', { p: w.rain }), w.place && t('weather.for', { place: w.place })].filter(Boolean).join(', ');
  return (
    <span className="weather-tag">
      <span className="weather-now" role="img" aria-label={words} title={words}>
        <Icon aria-hidden="true" />
        {`${w.temp}°${rain ? ` · ${w.rain}%` : ''}`}
      </span>
      ·
      {/* A link, not a button: inside a field's label a button would take the label from the field. */}
      <a
        className="weather-credit"
        href={OPEN_METEO}
        onClick={(e) => {
          e.preventDefault();
          useStore.getState().platform.openExternal(OPEN_METEO);
        }}
      >
        Open-Meteo
      </a>
    </span>
  );
}
