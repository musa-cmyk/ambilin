# FFmpeg components Ambilin needs (merge, remux, extract/convert audio, HLS, subtitles in containers).
# Shared by build-ffmpeg.sh (Windows cross build in CI) and local checks.
FF_COMPONENTS=(
  --disable-everything --disable-autodetect --disable-doc --disable-debug
  --disable-ffplay --disable-ffprobe --disable-avdevice
  --enable-small --enable-static --disable-shared
  --enable-protocol=file,pipe,http,https,tcp,tls,hls,crypto,data,concat
  --enable-demuxer=mov,matroska,mp3,aac,ogg,flac,wav,hls,mpegts,flv,webvtt,srt,ass,concat,mjpeg,image2
  --enable-muxer=mp4,ipod,mov,matroska,webm,mp3,adts,ogg,opus,wav,flac,mpegts,null,srt,webvtt,ass
  --enable-decoder=aac,aac_latm,mp3,mp3float,opus,vorbis,flac,alac,pcm_s16le,pcm_s24le,pcm_f32le,vp9,webvtt,subrip,srt,ass,ssa,mov_text
  --enable-encoder=aac,mov_text,subrip,srt,webvtt,ass,ssa
  --enable-parser=aac,aac_latm,h264,hevc,vp8,vp9,av1,opus,vorbis,mpegaudio,flac
  --enable-bsf=aac_adtstoasc,h264_mp4toannexb,hevc_mp4toannexb,vp9_superframe,extract_extradata,null
  --enable-filter=aresample,aformat,anull,null,copy,acopy,format
)
