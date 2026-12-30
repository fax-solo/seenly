const MAP = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
/** Titles come from arbitrary web pages: everything printed goes through this. */
export const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (char) => MAP[char]);
export const CATS = { ANIME: 'Anime', SERIES: 'Series', MOVIES: 'Films', CARTOONS: 'Cartoons', OTHER: 'Other video' };
export const STATUS = { PLAN_TO_WATCH: 'Planned', WATCHING: 'Watching', COMPLETED: 'Completed', ON_HOLD: 'On hold', DROPPED: 'Dropped' };
export const TYPE = { ANIME_SERIES: 'Anime', ANIME_MOVIE: 'Anime film', CARTOON_SERIES: 'Cartoon', CARTOON_MOVIE: 'Animated film', TV_SERIES: 'Series', MOVIE: 'Film', DOCUMENTARY_SERIES: 'Documentary series', DOCUMENTARY_MOVIE: 'Documentary' };
export function duration(seconds) {
  const minutes = Math.round(seconds / 60);
  if (seconds > 0 && minutes === 0) return '<1m';
  if (minutes < 60) return `${minutes}m`;
  return minutes % 60 ? `${Math.floor(minutes / 60)}h ${minutes % 60}m` : `${minutes / 60}h`;
}
export const plural = (count, word) => `${count.toLocaleString()} ${word}${count === 1 ? '' : 's'}`;
export const episodeCode = (season, number) => (number == null ? '' : `${season ? `S${season} ` : ''}E${number}`);
export function ago(ms) {
  const minutes = Math.round((Date.now() - ms) / 60000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 1440) return `${plural(Math.round(minutes / 60), 'hour')} ago`;
  return new Date(ms).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
}
export function dayName(iso) {
  const date = new Date(`${iso}T12:00:00`);
  const diff = Math.round((date - new Date().setHours(12, 0, 0, 0)) / 86_400_000);
  return diff === 0 ? 'Today' : diff === 1 ? 'Tomorrow' : diff === -1 ? 'Yesterday'
    : date.toLocaleDateString(undefined, { weekday: 'long', day: 'numeric', month: 'long', ...(date.getFullYear() === new Date().getFullYear() ? {} : { year: 'numeric' }) });
}
