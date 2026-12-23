"""Compare MP4 files exported on a device with the Telegram reference (reference-metadata/)."""
import json, pathlib, struct, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
REFERENCE = json.loads((ROOT / "reference-metadata/probe.json").read_text())
VIDEO_KEYS = ["codec_name", "profile", "codec_tag_string", "width", "height", "coded_width", "coded_height",
              "has_b_frames", "pix_fmt", "level", "color_range", "color_space", "color_transfer",
              "color_primaries", "refs", "is_avc", "nal_length_size", "id", "time_base"]
AUDIO_KEYS = ["codec_name", "profile", "codec_tag_string", "sample_rate", "channels", "channel_layout",
              "id", "time_base", "extradata_size"]
CONTAINERS = {"moov", "trak", "mdia", "minf", "stbl", "dinf"}


def run(*args):
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout


def boxes(data, start=0, end=None, path=""):
    end = len(data) if end is None else end
    while start + 8 <= end:
        size, kind = struct.unpack(">I4s", data[start:start + 8])
        name = path + "/" + kind.decode("latin1")
        yield name, data[start + 8:start + size]
        if kind.decode("latin1") in CONTAINERS:
            yield from boxes(data, start + 8, start + size, name)
        start += size


def reference_box_order():
    stack, result = [], []
    for line in (ROOT / "reference-metadata/boxes.txt").read_text().splitlines():
        depth = (len(line) - len(line.lstrip())) // 2
        stack = stack[:depth] + [line.split()[0]]
        result.append("/" + "/".join(stack))
    return result


def check(path, seconds, fps):
    problems = []
    probe = json.loads(run("ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", path))
    audio, video = probe["streams"]
    ref_audio, ref_video = REFERENCE["streams"]

    def same(label, actual, expected):
        print(f"{'ok ' if actual == expected else 'BAD'} {label}: {actual} (reference {expected})")
        if actual != expected:
            problems.append(f"{label}={actual}, reference {expected}")

    def within(label, actual, low, high):
        print(f"{'ok ' if low <= actual <= high else 'BAD'} {label}: {actual:.6g} (allowed {low:.6g}..{high:.6g})")
        if not low <= actual <= high:
            problems.append(f"{label}={actual:.6g}, allowed {low:.6g}..{high:.6g}")

    for key in VIDEO_KEYS:
        same("video." + key, video.get(key), ref_video.get(key))
    for key in AUDIO_KEYS:
        same("audio." + key, audio.get(key), ref_audio.get(key))
    for stream, reference in ((audio, ref_audio), (video, ref_video)):
        for key in ("handler_name", "language", "vendor_id"):
            same(f"{stream['codec_type']}.{key}", stream["tags"].get(key), reference["tags"].get(key))
    for key in ("major_brand", "minor_version", "compatible_brands"):
        same(key, probe["format"]["tags"].get(key), REFERENCE["format"]["tags"].get(key))

    data = pathlib.Path(path).read_bytes()
    parsed = list(boxes(data))
    same("box order", [name for name, _ in parsed], reference_box_order())
    # 1 video chunk then 10 AAC frames per audio chunk.
    stsc = [body for name, body in parsed if name.endswith("/stsc")][0]
    same("audio frames per chunk", struct.unpack(">I", stsc[12:16])[0], 10)
    avcc = [body for name, body in parsed if name.endswith("/stsd")][1].split(b"avcC")[1]
    same("avcC header", avcc[:4].hex(), "01420002")

    packets = json.loads(run("ffprobe", "-v", "error", "-select_streams", "v", "-show_entries",
                             "packet=flags", "-of", "json", path))["packets"]
    keyframes = [i for i, packet in enumerate(packets) if "K" in packet["flags"]]
    same("keyframes", keyframes, list(range(0, len(packets), 30)))
    within("video fps", len(packets) / float(video["duration"]), fps - 0.5, fps + 0.5)
    within("video duration", float(video["duration"]), seconds - 0.1, seconds + 0.1)
    within("audio duration", float(audio["duration"]), seconds - 0.1, seconds + 0.1)
    run("ffmpeg", "-v", "error", "-xerror", "-i", path, "-f", "null", "-")
    print("video bitrate", video.get("bit_rate"), "audio bitrate", audio.get("bit_rate"))
    return problems


def check_picture(source, exported, start):
    """The circle must show the right frame, upright and with the right colours."""
    graph = (f"[0:v]trim=start={start},setpts=PTS-STARTPTS,crop='min(iw,ih)':'min(iw,ih)',"
             "scale=384:384:flags=area:out_color_matrix=bt601:out_range=tv,format=yuv420p,crop=240:240[a];"
             "[1:v]format=yuv420p,crop=240:240[b];[b][a]psnr=shortest=1")
    text = subprocess.run(["ffmpeg", "-i", source, "-i", exported, "-lavfi", graph, "-f", "null", "-"],
                          capture_output=True, text=True).stderr
    average = float(text.split("average:")[-1].split()[0])
    print("circle PSNR against source:", average)
    return [] if average > 22 else [f"circle PSNR {average} dB"]


if __name__ == "__main__":
    inputs, outputs = map(pathlib.Path, sys.argv[1:3])
    failures = check(str(outputs / "round_portrait.mp4"), 6, 30)
    failures += check_picture(str(inputs / "portrait.mp4"), str(outputs / "round_portrait.mp4"), 1)
    print("---- 1080p60 HEVC without audio")
    failures += check(str(outputs / "round_landscape60.mp4"), 3, 30)
    failures += check_picture(str(inputs / "landscape60.mp4"), str(outputs / "round_landscape60.mp4"), 0)
    if failures:
        sys.exit("DIFFERS FROM REFERENCE: " + "; ".join(failures))
    print("ALL CHARACTERISTICS MATCH")
