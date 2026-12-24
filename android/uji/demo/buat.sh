#!/bin/sh
# Demo page for the README pictures: our own drawing as an 80 s video in several qualities (HLS). Usage: buat.sh <out-dir> <thumbnail-url>
set -e
D=$(cd "$(dirname "$0")" && pwd); O=$1; mkdir -p "$O"; echo "#EXTM3U" > "$O/video.m3u8"
for q in 1920x1080:4200000 1280x720:2100000 854x480:1000000 640x360:600000; do
  s=${q%%:*}; h=${s#*x}; w=${s%x*}
  ffmpeg -loglevel error -y -loop 1 -i "$D/sampul.jpg" -f lavfi -i "sine=f=330:r=44100" -t 80 -r 24 -vf "scale=$w:$h" \
    -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 48 -c:a aac -b:a 96k -hls_time 4 -hls_playlist_type vod -hls_segment_filename "$O/$h-%02d.ts" "$O/$h.m3u8"
  printf '#EXT-X-STREAM-INF:BANDWIDTH=%s,RESOLUTION=%s,CODECS="avc1.640028,mp4a.40.2"\n%s.m3u8\n' "${q#*:}" "$s" "$h" >> "$O/video.m3u8"
done
cat > "$O/daur-air.html" <<H
<!DOCTYPE html><html><head><meta charset="utf-8"><title>Daur Air untuk Kelas 4</title>
<script type="application/ld+json">{"@context":"https://schema.org","@type":"VideoObject","name":"Daur Air untuk Kelas 4","description":"Video contoh","thumbnailUrl":"$2","duration":"PT1M20S","uploadDate":"2026-12-25","author":{"@type":"Person","name":"Ruang Digital"},"contentUrl":"http://127.0.0.1:8000/video.m3u8"}</script></head><body></body></html>
H
