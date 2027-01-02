import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { YTMusic } from 'youtubei.js';
import { parseHomeResponse } from './api';
import { mapAlbum, mapArtist, mapCategories, mapHome, mapPlaylist, mapSearch, mapShelves, mapSuggestions } from './mappers';

// Real responses captured by web/scripts/capture-fixtures.mjs (prompt §0:
// parsers are tested against what YouTube actually sends). YouTube.js parses
// them exactly as it would a live response.

const fixture = (name: string) =>
  JSON.parse(readFileSync(fileURLToPath(new URL(`../../../../fixtures/innertube/${name}.json`, import.meta.url)), 'utf8'));
const response = (name: string) => ({ success: true, status_code: 200, data: fixture(name) }) as never;
const actions = { session: { context: { client: {} } } } as never;

describe('home', () => {
  it('maps every carousel into a titled shelf with items', () => {
    const shelves = mapHome(new YTMusic.HomeFeed(response('browse-home'), actions));
    expect(shelves.length).toBeGreaterThan(1);
    for (const shelf of shelves) {
      expect(shelf.title).not.toBe('');
      expect(shelf.items.length).toBeGreaterThan(0);
      for (const item of shelf.items) {
        expect(item.id).not.toBe('');
        expect(item.title).not.toBe('');
        expect(item.thumbnail).toMatch(/^https:/);
      }
    }
    // This capture (signed out) holds playlist and album carousels only.
    expect(shelves.every((s) => s.layout === 'square' || s.layout === 'video')).toBe(true);
  });

  it('tolerates and maps MusicGridCarouselShelfView and unknown sections on initial Home load', async () => {
    const raw = fixture('browse-home') as {
      contents: {
        singleColumnBrowseResultsRenderer: {
          tabs: Array<{
            tabRenderer: {
              selected?: boolean;
              content: {
                sectionListRenderer: {
                  contents: unknown[];
                  continuations?: Array<{ nextContinuationData?: { continuation?: string } }>;
                };
              };
            };
          }>;
        };
      };
    };
    const sectionList = raw.contents.singleColumnBrowseResultsRenderer.tabs[0]!.tabRenderer.content.sectionListRenderer;
    const baseCount = mapHome(new YTMusic.HomeFeed(response('browse-home'), actions)).length;

    const gridCarousel = {
      musicGridCarouselShelfView: {
        header: {
          musicCarouselShelfBasicHeaderRenderer: {
            title: { runs: [{ text: 'Quick picks' }] },
            moreContentButton: {
              buttonRenderer: {
                navigationEndpoint: { browseEndpoint: { browseId: 'FEmusic_quick_picks' } },
              },
            },
          },
        },
        contents: [
          {
            musicResponsiveListItemRenderer: {
              flexColumns: [
                {
                  musicResponsiveListItemFlexColumnRenderer: {
                    text: {
                      runs: [
                        {
                          text: 'Nattu Nattu',
                          navigationEndpoint: {
                            watchEndpoint: {
                              videoId: 'OsU0CGZoV8E',
                              watchEndpointMusicSupportedConfigs: {
                                watchEndpointMusicConfig: { musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' },
                              },
                            },
                          },
                        },
                      ],
                    },
                  },
                },
                {
                  musicResponsiveListItemFlexColumnRenderer: {
                    text: { runs: [{ text: 'Rahul Sipligunj' }] },
                  },
                },
              ],
              thumbnail: {
                musicThumbnailRenderer: {
                  thumbnail: { thumbnails: [{ url: 'https://lh3.googleusercontent.com/cover=w544-h544', width: 544, height: 544 }] },
                },
              },
              playlistItemData: { videoId: 'OsU0CGZoV8E' },
            },
          },
        ],
      },
    };

    const lockupGridCarousel = {
      musicGridCarouselShelfView: {
        header: {
          sectionHeaderViewModel: {
            headline: { content: 'Fresh albums' },
          },
        },
        contents: [
          {
            lockupViewModel: {
              contentId: 'MPREb_testAlbum1',
              contentType: 'ALBUM',
              metadata: {
                lockupMetadataViewModel: {
                  title: { content: 'Midnight Signals' },
                  metadata: {
                    contentMetadataViewModel: {
                      metadataRows: [{ metadataParts: [{ text: { content: 'Album' } }, { text: { content: 'Various Artists' } }] }],
                    },
                  },
                },
              },
              contentImage: {
                thumbnailViewModel: {
                  image: {
                    sources: [{ url: 'https://lh3.googleusercontent.com/album=w544-h544', width: 544, height: 544 }],
                  },
                },
              },
            },
          },
        ],
      },
    };

    const tasteBuilder = { musicTasteBuilderShelfRenderer: { someUnsupportedFlag: true } };

    sectionList.contents.unshift(gridCarousel, tasteBuilder);
    sectionList.contents.push(lockupGridCarousel);

    const parsed = await parseHomeResponse(raw);
    expect(parsed.shelves.length).toBe(baseCount + 2);
    expect(parsed.shelves[0]?.title).toBe('Quick picks');
    expect(parsed.shelves[0]?.layout).toBe('tracks');
    expect(parsed.shelves[0]?.seeAll).toEqual({ browseId: 'FEmusic_quick_picks', params: null });
    expect(parsed.shelves[0]?.items[0]?.id).toBe('OsU0CGZoV8E');

    const lockupShelf = parsed.shelves.find((s) => s.title === 'Fresh albums');
    expect(lockupShelf?.layout).toBe('square');
    expect(lockupShelf?.items[0]).toMatchObject({
      id: 'MPREb_testAlbum1',
      kind: 'album',
      title: 'Midnight Signals',
      subtitle: 'Album • Various Artists',
      thumbnail: 'https://lh3.googleusercontent.com/album=w544-h544',
    });
  });

  it('parses Home continuations with MusicGridCarouselShelfView and handles empty continuation cleanly', async () => {
    const continuationRaw = {
      continuationContents: {
        sectionListContinuation: {
          contents: [
            {
              musicGridCarouselShelfView: {
                header: { sectionHeaderViewModel: { headline: { content: 'Trending Grid' } } },
                contents: [
                  {
                    musicTwoRowItemRenderer: {
                      title: { runs: [{ text: 'Night Drive' }] },
                      subtitle: { runs: [{ text: 'Playlist • Raaga' }] },
                      navigationEndpoint: { browseEndpoint: { browseId: 'VLPL_night_drive' } },
                      thumbnailRenderer: {
                        musicThumbnailRenderer: {
                          thumbnail: { thumbnails: [{ url: 'https://lh3.googleusercontent.com/pl=w544-h544', width: 544, height: 544 }] },
                        },
                      },
                    },
                  },
                ],
              },
            },
            {
              musicGridCarouselShelfView: {
                header: { carouselTitleViewModel: { title: 'Column Picks' } },
                columns: [
                  {
                    items: [
                      {
                        lockupViewModel: {
                          contentId: 'MPREb_colAlbum1',
                          contentType: 'ALBUM',
                          metadata: { lockupMetadataViewModel: { title: { content: 'Echoes' } } },
                          contentImage: {
                            thumbnailViewModel: {
                              image: { sources: [{ url: 'https://lh3.googleusercontent.com/col=w544-h544', width: 544, height: 544 }] },
                            },
                          },
                        },
                      },
                    ],
                  },
                ],
              },
            },
            { musicTasteBuilderShelfRenderer: { ignored: true } },
          ],
          continuations: [{ nextContinuationData: { continuation: 'next-home-token-2' } }],
        },
      },
    };

    const page = await parseHomeResponse(continuationRaw);
    expect(page.continuation).toBe('next-home-token-2');
    expect(page.shelves).toHaveLength(2);
    expect(page.shelves[0]?.title).toBe('Trending Grid');
    expect(page.shelves[0]?.items[0]?.id).toBe('VLPL_night_drive');
    expect(page.shelves[1]?.title).toBe('Column Picks');
    expect(page.shelves[1]?.items[0]?.id).toBe('MPREb_colAlbum1');

    const ended = await parseHomeResponse({});
    expect(ended).toEqual({ shelves: [], continuation: null });
  });
});

describe('explore', () => {
  it('lays out a list of songs as a tracks shelf', () => {
    const explore = new YTMusic.Explore(response('browse-explore'));
    const trending = mapShelves(explore.sections).find((s) => s.items[0]?.kind === 'video' && s.layout === 'tracks');
    expect(trending?.items.length).toBeGreaterThan(0);
  });

  it('maps new releases as albums and new videos as wide', () => {
    const explore = new YTMusic.Explore(response('browse-explore'));
    const shelves = mapShelves(explore.sections);
    const albums = shelves.find((s) => s.items[0]?.kind === 'album');
    expect(albums?.layout).toBe('square');
    expect(albums?.seeAll?.browseId).toMatch(/^FEmusic_/);
    expect(shelves.some((s) => s.layout === 'video')).toBe(true);
  });
});

describe('album', () => {
  const album = mapAlbum('MPREb_test', new YTMusic.Album(response('browse-album')));

  it('reads the header', () => {
    expect(album.title).not.toBe('');
    expect(album.subtitle).toMatch(/•/);
    expect(album.meta).toMatch(/songs?|minutes?/i);
    expect(album.thumbnail).toMatch(/^https:/);
    expect(album.artists.length).toBeGreaterThan(0);
    expect(album.artists[0]!.id).toMatch(/^UC/);
    expect(album.playlistId).toMatch(/^OLAK/);
  });

  it('reads numbered tracks with durations', () => {
    expect(album.tracks.length).toBeGreaterThan(3);
    album.tracks.forEach((track, i) => {
      expect(track.videoId).toMatch(/^[\w-]{11}$/);
      expect(track.title).not.toBe('');
      expect(track.index).toBe(i + 1);
      expect(track.durationSec).toBeGreaterThan(0);
    });
  });
});

describe('playlist', () => {
  it('reads the header and tracks with artists and artwork', () => {
    const page = new YTMusic.Playlist(response('browse-playlist'), actions);
    const playlist = mapPlaylist('VLtest', page);
    expect(playlist.title).not.toBe('');
    expect(playlist.thumbnail).toMatch(/^https:/);
    expect(playlist.tracks.length).toBeGreaterThan(3);
    const track = playlist.tracks[0]!;
    expect(track.artists.length).toBeGreaterThan(0);
    expect(track.thumbnail).toMatch(/^https:/);
    expect(track.durationSec).toBeGreaterThan(0);
  });
});

describe('artist', () => {
  it('reads the hero, top songs and shelves', () => {
    const artist = mapArtist('UCtest', new YTMusic.Artist(response('browse-artist'), actions));
    expect(artist.name).not.toBe('');
    expect(artist.heroImage).toMatch(/^https:/);
    expect(artist.topSongs.length).toBeGreaterThan(0);
    expect(artist.shelves.some((s) => s.items[0]?.kind === 'album')).toBe(true);
    expect(artist.shelves.some((s) => s.layout === 'circle')).toBe(true);
  });
});

describe('search', () => {
  it('groups results by kind behind a top result', () => {
    const results = mapSearch(new YTMusic.Search(response('search-all'), actions, { is_filtered: false } as never));
    expect(results.top.length).toBeGreaterThan(1);
    expect(results.top[0]!.title).not.toBe('');
    expect(results.songs.length).toBeGreaterThan(0);
    expect(results.albums.length + results.playlists.length).toBeGreaterThan(0);
    const ids = [...results.songs, ...results.albums, ...results.artists, ...results.playlists, ...results.videos].map((i) => i.id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('extracts unlinked artists from MusicCardShelf subtitles and song bylines', () => {
    const mapped = mapSearch({
      contents: [
        {
          type: 'MusicCardShelf',
          title: { text: 'Kings & Queens' },
          subtitle: { text: 'Video • Ava Max • 539M views • 2:43' },
          on_tap: {
            payload: {
              videoId: 'jH1RNk8954Q',
            },
          },
        },
        {
          type: 'ItemSection',
          contents: [
            {
              type: 'MusicResponsiveListItem',
              id: 'WOu_TW0F2rw',
              item_type: 'song',
              title: 'Kings & Queens',
              artists: [],
              flex_columns: [
                { title: { text: 'Kings & Queens' } },
                { title: { text: 'KIZZT • KIZZT • 2:40' } },
              ],
              album: { name: 'KIZZT', id: 'MPREb_KIZZT' },
              duration: { seconds: 160 },
            },
          ],
        },
      ],
    });
    expect(mapped.top[0]?.artists).toEqual([{ name: 'Ava Max', id: null }]);
    expect(mapped.top[0]?.durationSec).toBe(163);
    expect(mapped.songs[0]?.artists).toEqual([{ name: 'KIZZT', id: null }]);
  });
});

describe('suggestions', () => {
  it('splits completions into typed and remaining parts', async () => {
    // As YouTube.js's getSearchSuggestions reads them.
    const { Parser, YTNodes } = await import('youtubei.js');
    const parsed = Parser.parseResponse(fixture('search-suggestions'));
    const suggestions = mapSuggestions(parsed.contents_memo!.getType(YTNodes.SearchSuggestionsSection));
    expect(suggestions.queries.length).toBeGreaterThan(0);
    expect(suggestions.queries[0]!.typed + suggestions.queries[0]!.rest).toBe(suggestions.queries[0]!.text);
  });
});

describe('categories', () => {
  it('reads tile titles, colours and links from the raw moods page', () => {
    const groups = mapCategories(fixture('browse-moods-and-genres'));
    expect(groups.map((g) => g.title)).toEqual(expect.arrayContaining(['Genres']));
    const tile = groups[0]!.categories[0]!;
    expect(tile.title).not.toBe('');
    expect(tile.color).toMatch(/^rgb\(/);
    expect(tile.link.browseId).toBe('FEmusic_moods_and_genres_category');
  });
});
