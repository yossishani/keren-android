#!/usr/bin/env python3
"""Keren API checks, against the local Docker stack (docker compose up -d).

    python3 tools/api-test.py                 # http://localhost:8095/api/v1, token from api/config.local.php
    python3 tools/api-test.py --base URL --token T

Writes create a playlist, a talk and a message and delete them again. Never point this at production with the token.
"""
import argparse, json, os, re, sys, urllib.error, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ap = argparse.ArgumentParser()
ap.add_argument('--base', default='http://localhost:8095/api/v1')
ap.add_argument('--token')
args = ap.parse_args()
if args.token is None:
    src = open(os.path.join(HERE, '..', 'api', 'config.local.php'), encoding='utf-8').read()
    args.token = re.search(r"'admin_token'\s*=>\s*'([^']*)'", src).group(1)
if 'localhost' not in args.base and '127.0.0.1' not in args.base:
    sys.exit('Refusing: this test writes. Use the local stack.')

fails = 0


def call(method, path, body=None, token=None, headers=None):
    req = urllib.request.Request(args.base + path, method=method,
                                 data=json.dumps(body).encode() if body is not None else None)
    req.add_header('Content-Type', 'application/json')
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else None), dict(r.headers)
    except urllib.error.HTTPError as e:
        raw = e.read()
        return e.code, (json.loads(raw) if raw else None), dict(e.headers)


def check(name, cond, info=''):
    global fails
    print(('  ok   ' if cond else '  FAIL ') + name + ('' if cond else f'  -> {info}'))
    if not cond:
        fails += 1


print('reads')
s, d, h = call('GET', '/settings')
check('settings 200 with both podcasts', s == 200 and len(d['data']['podcasts']) == 2, (s, d))
check('settings whatsapp is the short link', d['data']['links']['whatsapp'].endswith('/l/whatsapp'))
s, _, h2 = call('GET', '/settings', headers={'If-None-Match': h.get('ETag', '')})
check('ETag gives 304', s == 304, s)

# Episodes come every two weeks and articles rarely, so the newest few are often all episodes: look wide.
s, d, _ = call('GET', '/feed?limit=100')
types = {e['type'] for e in d['data']}
dates = [e['date'] for e in d['data']]
check('feed holds articles and episodes (events have no announce date)', types == {'article', 'episode'}, types)
check('feed newest first', dates == sorted(dates, reverse=True))

s, d, _ = call('GET', '/events')
check('events: upcoming only', s == 200 and d['data'] and all(not e['past'] for e in d['data']), d)
check('event ids are event:<date>-<hash5>', all(__import__('re').fullmatch(r'event:\d{4}-\d{2}-\d{2}-[0-9a-f]{5}', e['id']) for e in d['data']))
check('events in date order', [e['start_date'] for e in d['data']] == sorted(e['start_date'] for e in d['data']))
check('every event has title, dates and label', all(e['title'] and e['start_date'] and e['shown_as'] for e in d['data']))
check('some events are featured (front page)', any(e['featured'] for e in d['data']))
up = d['data'][0]
s, d, _ = call('GET', '/events?past=1')
check('events?past=1 includes past', any(e['past'] for e in d['data']), len(d['data']))
s, d, _ = call('GET', '/events/' + urllib.parse.quote(up['id']))
check('event by id', s == 200 and d['data']['id'] == up['id'], s)
s, d, _ = call('GET', '/events/' + up['id'][6:])
check('event by id without prefix', s == 200, s)

s, d, _ = call('GET', '/articles?limit=5&offset=0')
check('articles paged', s == 200 and len(d['data']) == 5 and d['meta']['total'] >= 5, d.get('meta'))
first = d['data'][0]
s, d, _ = call('GET', '/articles/' + urllib.parse.quote(first['slug']))
check('article has html and text', s == 200 and d['data']['html'] and d['data']['text'], s)
check('article html has no styling', 'style=' not in d['data']['html'] and '<script' not in d['data']['html'])
check('article text has no markup or \\r', '<' not in d['data']['text'] and '\r' not in d['data']['text'])
s, d2, _ = call('GET', '/articles/' + urllib.parse.quote(first['id']))
check('article by id (article:slug)', s == 200 and d2['data']['id'] == first['id'], s)

s, d, _ = call('GET', '/podcasts/dharma-talks?limit=2')
check('podcast episodes', s == 200 and len(d['data']['episodes']) == 2 and d['data']['episodes'][0]['audio_url'].startswith('http'), s)
ep = d['data']['episodes'][0]
s, d, _ = call('GET', '/episodes/' + urllib.parse.quote(ep['id']))
check('episode by id', s == 200 and d['data']['guid'] == ep['guid'], s)

s, d, _ = call('GET', '/links/whatsapp')
check('links/whatsapp', s == 200 and 'chat.whatsapp.com' in d['data']['destination'], d)
s, d, _ = call('GET', '/links/podcast-dharma-talks')
check('links from the plugin table', s == 200 and 'spotify' in d['data']['destination'], d)

print('errors')
for path, code in [('/nope', 404), ('/articles/no-such-article', 404), ('/events/999999', 404),
                   ('/events/abc', 404), ('/links/no-such-tag', 404), ('/articles?limit=x', 400)]:
    s, d, _ = call('GET', path)
    check(f'GET {path} -> {code}', s == code and 'error' in d, (s, d))
s, d, _ = call('DELETE', '/articles')
check('DELETE /articles -> 405', s == 405, s)

print('no writes yet')
for m, path in [('POST', '/events'), ('PATCH', '/events/x'), ('DELETE', '/events/x')]:
    s, d, _ = call(m, path, {'title': 'x'}, token=args.token)
    check(f'{m} {path} -> 405 (events are edited on the pages)', s == 405, (s, d))

print('playlists, talks, messages')
T = args.token
s, _, _ = call('POST', '/playlists', {'title': 'x'})
check('create playlist without token -> 401', s == 401, s)
s, d, _ = call('POST', '/playlists', {'title': '', 'kind': 'nope', 'is_published': 'maybe', 'bogus': 1}, token=T)
check('invalid playlist -> 422 with details', s == 422 and {'title', 'kind', 'is_published', 'unknown'} <= set(d['error']['details']), d)
s, d, _ = call('POST', '/playlists', {'title': 'ריטריט בדיקה', 'subtitle': 'שבעה ימים'}, token=T)
check('create playlist -> 201, a draft', s == 201 and d['data']['is_published'] is False and d['data']['id'].startswith('playlist:'), (s, d))
pl = d['data']['id']
s, d, _ = call('GET', '/playlists')
check('draft hidden from the public list', all(p['id'] != pl for p in d['data']))
s, _, _ = call('GET', '/playlists/' + pl)
check('draft hidden from the public by id', s == 404, s)
s, d, _ = call('GET', '/playlists', token=T)
check('draft listed with token', any(p['id'] == pl for p in d['data']))

s, d, _ = call('POST', '/talks', {'title': 'שיחת בדיקה', 'audio_url': 'ftp://x'}, token=T)
check('talk with a non-http audio_url -> 422', s == 422 and 'audio_url' in d['error']['details'], d)
s, d, _ = call('POST', '/talks', {'title': 'שיחת בדיקה', 'audio_url': 'https://kerenarbel.com/wp-content/uploads/test.mp3',
                                  'duration': 1800, 'recorded_on': '2026-05-10', 'source_url': 'https://youtu.be/dQw4w9WgXcQ'}, token=T)
check('create talk -> 201 with youtube id', s == 201 and d['data']['youtube_id'] == 'dQw4w9WgXcQ', (s, d))
talk = d['data']['id']

s, d, _ = call('GET', '/podcasts/dharma-talks?limit=2')
eps = [e['id'] for e in d['data']['episodes']]
items = [eps[0], {'id': talk, 'note': 'להאזין בערב הראשון'}, first['id'], eps[1]]
s, d, _ = call('PUT', f'/playlists/{pl}/items', {'items': items + ['episode:does-not-exist']}, token=T)
check('items: unknown id -> 422', s == 422 and 'items[4]' in d['error']['details'], d)
s, d, _ = call('PUT', f'/playlists/{pl}/items', {'items': [eps[0], eps[0]]}, token=T)
check('items: duplicate -> 422', s == 422, d)
s, d, _ = call('PUT', f'/playlists/{pl}/items', {'items': ['event:x']}, token=T)
check('items: events cannot be played -> 422', s == 422, d)
s, d, _ = call('PUT', f'/playlists/{pl}/items', {'items': items}, token=T)
check('items saved in order', s == 200 and [i['id'] for i in d['data']['items']] == [eps[0], talk, first['id'], eps[1]], (s, d))
s, d, _ = call('PATCH', '/playlists/' + pl, {'is_published': True}, token=T)
check('publish', s == 200 and d['data']['is_published'] is True and d['data']['item_count'] == 4, d)
s, d, _ = call('GET', '/playlists/' + pl)
its = d['data']['items'] if s == 200 else []
check('public playlist resolves its items', s == 200 and [i['type'] for i in its] == ['episode', 'talk', 'article', 'episode']
      and all(i['item'] for i in its) and its[1]['note'] == 'להאזין בערב הראשון', (s, d))
check('resolved article has no html', s == 200 and 'html' not in its[2]['item'])

s, d, _ = call('DELETE', '/talks/' + talk, token=T)
check('delete a talk that is in a playlist -> 409', s == 409 and pl in d['error']['details']['playlists'], d)
s, d, _ = call('PUT', f'/playlists/{pl}/items', {'items': [eps[1], eps[0]]}, token=T)
check('reorder / remove', s == 200 and [i['id'] for i in d['data']['items']] == [eps[1], eps[0]], d)
s, _, _ = call('DELETE', '/talks/' + talk, token=T)
check('delete talk once free -> 200', s == 200, s)

s, d, _ = call('POST', '/messages', {'title': 'הודעת בדיקה', 'body': 'שלום', 'item_id': 'episode:nope'}, token=T)
check('message pointing at nothing -> 422', s == 422, d)
s, d, _ = call('POST', '/messages', {'title': 'הודעת בדיקה', 'body': 'נפתחה ההרשמה', 'item_id': pl}, token=T)
check('create message -> 201, pending push', s == 201 and d['data']['push_status'] == 'pending', (s, d))
msg = d['data']['id']
mdate = d['data']['date']
s, d, _ = call('GET', '/feed?limit=5')
check('message is first in the feed', d['data'][0]['type'] == 'message' and d['data'][0]['item']['id'] == msg, d['data'][0])
s, d, _ = call('GET', '/messages?since=' + urllib.parse.quote(mdate))
check('messages?since= excludes it', all(m['id'] != msg for m in d['data']), d)
s, d, _ = call('GET', '/messages?since=bogus')
check('messages?since=bogus -> 400', s == 400, s)

s, _, _ = call('DELETE', '/messages/' + msg, token=T)
check('delete message', s == 200, s)
s, _, _ = call('DELETE', '/playlists/' + pl, token=T)
check('delete playlist', s == 200, s)
s, _, _ = call('GET', '/playlists/' + pl, token=T)
check('playlist gone', s == 404, s)

print()
print('ALL PASSED' if not fails else f'{fails} FAILED')
sys.exit(1 if fails else 0)
