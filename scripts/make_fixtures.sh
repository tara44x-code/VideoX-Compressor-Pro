#!/usr/bin/env bash
# مقاطع الاختبار الذاتي. تُنشأ وقت البناء ولا تُحفظ في المستودع.
set -euo pipefail
out="$(cd "$(dirname "$0")/.." && pwd)/app/src/androidTest/assets"; mkdir -p "$out"; cd "$out"
q="ffmpeg -v error -y"
$q -f lavfi -i "testsrc2=s=1280x720:r=30:d=6,noise=alls=12:allf=t" -f lavfi -i "sine=440:d=6" -c:v libx264 -preset veryfast -b:v 8M -pix_fmt yuv420p -c:a aac -b:a 128k land.mp4
$q -f lavfi -i "color=red:s=720x640:r=30:d=3" -f lavfi -i "color=blue:s=720x640:r=30:d=3" -f lavfi -i "sine=600:d=3" -filter_complex "[0][1]vstack,transpose=2,format=yuv420p[v]" -map "[v]" -map 2 -c:v libx264 -b:v 3M -c:a aac coded.mp4
$q -display_rotation:v:0 -90 -i coded.mp4 -c copy port.mp4; rm coded.mp4
$q -f lavfi -i "testsrc=s=640x360:r=24:d=3" -c:v libx264 -pix_fmt yuv420p silent.mp4
$q -f lavfi -i "testsrc2=s=960x540:r=30:d=15" -f lavfi -i "sine=520:d=15" -c:v libx264 -preset veryfast -b:v 5M -minrate 5M -maxrate 5M -bufsize 2M -pix_fmt yuv420p -c:a aac long.mp4
# أغنية 30 ثانية: صوت متغير الشدة، وصمت تام بين 10 و20
$q -f lavfi -i "color=orange:s=300x300:d=1" -frames:v 1 cover.jpg
$q -f lavfi -i "aevalsrc='if(between(t,10,20),0,(0.25+0.55*abs(sin(t*2.3)*cos(t*0.7)))*sin(2*PI*330*t))':d=30:s=44100" -i cover.jpg -map 0:a -map 1:v -c:a libmp3lame -b:a 192k -ac 2 -c:v copy -disposition:v attached_pic -metadata title="Test Song" -metadata artist="Test Artist" song.mp3; rm cover.jpg
# فريم أساسي واحد بأول 20 ثانية، مثل فيديوهات الذكاء الاصطناعي. الإضاءة تزيد كل ثانية، والصوت يبدأ عند 12، فينكشف أي انزياح
$q -f lavfi -i "color=black:s=640x360:r=24:d=20,geq=lum='16+floor(T)*10':cb=128:cr=128" -f lavfi -i "aevalsrc='if(lt(t,12),0,0.6*sin(2*PI*440*t))':d=20:s=44100" -c:v libx264 -g 9999 -keyint_min 9999 -sc_threshold 0 -pix_fmt yuv420p -c:a aac -ac 2 gop.mp4
# HLG بمستوى أبيض 75% (‏203 nits)
$q -f lavfi -i "color=black:s=960x540:r=30:d=2,format=gbrp10le,geq=r='if(lt(X,320),768,if(lt(X,640),0,768))':g='if(lt(X,320),0,768)':b='if(lt(X,640),0,768)',scale=out_color_matrix=bt2020:out_range=tv,format=yuv420p10le" -f lavfi -i "sine=500:d=2" \
  -c:v libx265 -preset fast -x265-params "log-level=error:colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc:range=limited" -color_primaries bt2020 -color_trc arib-std-b67 -colorspace bt2020nc -tag:v hvc1 -c:a aac hdr.mp4
ls -la
