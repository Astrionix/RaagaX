import { useMutation } from '@tanstack/react-query';
import { ListPlus, Search, X } from 'lucide-react';
import { useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router';
import { DetailHeader, detailButton, type SortOption } from '@/components/music/DetailHeader';
import { playList, shuffleList } from '@/components/music/play';
import { Select } from '@/components/Select';
import { EmptyState, LoadError, NeedsExtension } from '@/components/music/States';
import { TrackList } from '@/components/music/TrackList';
import { createPlaylist } from '@/data/music/api';
import { useSignedIn } from '@/data/music/queries';
import type { HeaderInfo } from '@/data/music/types';
import { SPOTIFY_LANGUAGES } from '@/data/spotify/api';
import { useSpotifySettings } from '@/data/spotify/canvas';
import { useSpotifyPlaylistInfo, useSpotifyRows } from '@/data/spotify/queries';
import { useExtension } from '@/extension/useExtension';
import { useSpotifySignedIn } from '@/extension/useSpotifyAuth';
import { useArtworkColor } from '@/lib/artworkColor';
import { usePageTint } from '@/lib/usePageTint';
import { PlaylistSkeleton } from '@/skeletons/PageSkeletons';
import { detailFooter } from './pageStyles';

const LANGUAGE_OPTIONS = [
  { value: '', label: 'No Preference' },
  ...SPOTIFY_LANGUAGES.map((lang) => ({ value: lang, label: lang })),
];

/**
 * A Spotify playlist as an ordinary playlist page (MainViewModel.openSpotifyPage):
 * Spotify's rows go up at once, each swapped for its YouTube Music song as the
 * match arrives. Import keeps the result as a YouTube Music playlist
 * (SpotifyImportAlert), with the songs that found nothing left out and named.
 */
export default function SpotifyPlaylistPage() {
  const id = decodeURIComponent(useParams().id ?? '');
  const extension = useExtension();
  const signedIn = useSpotifySignedIn();
  const info = useSpotifyPlaylistInfo(id);
  const rows = useSpotifyRows(id);
  const artworkColor = useArtworkColor(info.data?.imageUrl);
  usePageTint(artworkColor);
  const [sort, setSort] = useState<SortOption>('default');
  const [searchQuery, setSearchQuery] = useState('');
  const language = useSpotifySettings((s) => s.language);
  const setLanguage = useSpotifySettings((s) => s.setLanguage);

  const sortedRows = useMemo(() => {
    if (sort === 'default') return rows.rows;
    switch (sort) {
      case 'title-asc':
        return [...rows.rows].sort((a, b) => (a.title || '').localeCompare(b.title || '', undefined, { sensitivity: 'base' }));
      case 'title-desc':
        return [...rows.rows].sort((a, b) => (b.title || '').localeCompare(a.title || '', undefined, { sensitivity: 'base' }));
      case 'artist-asc':
        return [...rows.rows].sort((a, b) => {
          const aArtist = a.artists?.map((x) => x.name).join(', ') || '';
          const bArtist = b.artists?.map((x) => x.name).join(', ') || '';
          return aArtist.localeCompare(bArtist, undefined, { sensitivity: 'base' });
        });
      case 'date-added-desc':
        return [...rows.rows].reverse();
      case 'date-added-asc':
        return [...rows.rows];
      default:
        return rows.rows;
    }
  }, [rows.rows, sort]);

  const filteredRows = useMemo(() => {
    if (!searchQuery.trim()) return sortedRows;
    const q = searchQuery.trim().toLowerCase();
    return sortedRows.filter(
      (t) =>
        t.title.toLowerCase().includes(q) ||
        t.artists.some((a) => a.name.toLowerCase().includes(q))
    );
  }, [sortedRows, searchQuery]);

  if (extension.state === 'missing') return <NeedsExtension what="your Spotify playlists" />;
  if (!signedIn) return <EmptyState title="Sign in to Spotify" detail="Open Spotify in the sidebar to connect your account." />;
  if (rows.status === 'error' && !rows.rows.length) return <LoadError error={rows.error} onRetry={rows.retry} />;
  if (!info.data || (rows.status === 'loading' && !rows.rows.length)) return <PlaylistSkeleton />;

  const playable = sortedRows.filter((t) => !t.unavailable);
  const missing = sortedRows.filter((t) => t.unavailable === 'missing');
  const total = Math.max(rows.total, info.data.total);
  const meta = [
    `${total} ${total === 1 ? 'song' : 'songs'}`,
    rows.matching > 0 ? `finding on YouTube Music, ${rows.rows.length - rows.matching} of ${rows.rows.length}` : null,
    rows.matching === 0 && missing.length > 0 ? `${missing.length} not on YouTube Music` : null,
  ]
    .filter(Boolean)
    .join(' • ');
  const headerInfo: HeaderInfo = {
    title: info.data.name,
    subtitle: 'Spotify Playlist',
    meta,
    description: null,
    thumbnail: info.data.imageUrl,
    artists: info.data.owner ? [{ name: info.data.owner, id: null }] : [],
    explicit: false,
    library: null,
  };
  const context = { source: { title: info.data.name, type: 'playlist' as const, id: `spotify:${id}` } };

  return (
    <>
      <DetailHeader
        info={headerInfo}
        canPlay={playable.length > 0}
        onPlay={() => playList(playable, 0, context)}
        onShuffle={() => shuffleList(playable, context)}
        sort={sort}
        onSortChange={setSort}
        extra={<ImportButton title={info.data.name} videoIds={playable.map((t) => t.videoId)} ready={rows.matching === 0} />}
      />
      {sortedRows.length > 0 && (
        <div className="mx-(--body-gutter) mt-4 mb-2 flex flex-wrap items-center justify-between gap-3">
          <div className="relative flex min-w-[200px] max-w-sm flex-1 items-center">
            <Search size={15} strokeWidth={2.2} className="pointer-events-none absolute left-3 text-secondary" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search in playlist…"
              className="h-8 w-full rounded-lg border border-search-border bg-quinary pr-8 pl-8.5 type-callout text-primary placeholder:text-tertiary focus:border-primary/40 focus:outline-none"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                className="absolute right-2.5 text-secondary hover:text-primary"
              >
                <X size={14} />
              </button>
            )}
          </div>
          <div className="flex items-center gap-3">
            {searchQuery && (
              <span className="type-caption text-secondary">
                {filteredRows.length} of {sortedRows.length}
              </span>
            )}
            <label className="flex items-center gap-2 type-caption text-secondary">
              <span>Language</span>
              <Select
                label="Match language"
                value={language}
                options={LANGUAGE_OPTIONS}
                onChange={setLanguage}
              />
            </label>
          </div>
        </div>
      )}
      {searchQuery && filteredRows.length === 0 ? (
        <EmptyState title="No matching songs" detail={`No songs in this playlist match “${searchQuery}”.`} />
      ) : (
        <TrackList tracks={filteredRows} variant="playlist" source={context.source} />
      )}
      <footer className={detailFooter}>
        <p>From Spotify. Songs are matched to YouTube Music by title, artist and length.</p>
      </footer>
    </>
  );
}

/** Keeps the matched songs as a private YouTube Music playlist; asks once before writing to the account. */
function ImportButton({ title, videoIds, ready }: { title: string; videoIds: string[]; ready: boolean }) {
  const ytSignedIn = useSignedIn();
  const navigate = useNavigate();
  const [confirming, setConfirming] = useState(false);
  const create = useMutation({
    mutationFn: () => createPlaylist(title, videoIds, 'Imported from Spotify with Raaga'),
    onSuccess: (playlistId) => navigate(`/playlist/${encodeURIComponent(`VL${playlistId}`)}`),
  });
  if (!ytSignedIn) return null;
  const label = !ready
    ? 'Import to YouTube Music (matching…)'
    : create.isPending
      ? 'Importing…'
      : create.isError
        ? 'Import failed. Try again'
        : confirming
          ? `Make a private playlist of ${videoIds.length} songs?`
          : 'Import to YouTube Music';
  return (
    <button
      className={confirming ? detailButton.pill : detailButton.circle}
      aria-label={label}
      title={label}
      disabled={!ready || !videoIds.length || create.isPending}
      onClick={() => (confirming ? (setConfirming(false), create.mutate()) : setConfirming(true))}
      onBlur={() => setConfirming(false)}
    >
      <ListPlus size={18} strokeWidth={2.2} />
      {confirming && <span>Make Playlist</span>}
    </button>
  );
}
