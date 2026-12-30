import sys,subprocess,tempfile,wave,audioop,struct,zlib,unicodedata
from pathlib import Path
from litert_lm import Engine,Backend,ThinkingConfig,SamplerConfig,Contents,Content
def norm(s):return "".join(x for x in unicodedata.normalize("NFD",s.lower()) if unicodedata.category(x)!="Mn")
def make_png():
    def chunk(tag,data):return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data)&0xffffffff)
    w=h=128;raw=b"".join(b"\0"+b"\xff\x00\x00"*w for _ in range(h))
    return b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",w,h,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(raw))+chunk(b"IEND",b"")
with tempfile.TemporaryDirectory() as d:
    source=Path(d)/"speech.wav";out=Path(d)/"mono16k.wav"
    subprocess.run(["espeak-ng","-v","es","-s","140","-w",str(source),"Hola. Buenos días. La capital de Ecuador es Quito."],check=True)
    with wave.open(str(source),"rb") as f:
        samples=f.readframes(f.getnframes());rate=f.getframerate();width=f.getsampwidth();channels=f.getnchannels()
    assert channels==1 and width==2
    samples=audioop.ratecv(samples,2,1,rate,16000,None)[0]
    with wave.open(str(out),"wb") as f:f.setnchannels(1);f.setsampwidth(2);f.setframerate(16000);f.writeframes(samples)
    with Engine(sys.argv[1],backend=Backend.CPU(thread_count=3),audio_backend=Backend.CPU(thread_count=2),vision_backend=Backend.CPU(thread_count=2),max_num_tokens=2048) as engine:
        def run(contents,system):
            with engine.create_conversation(system_message=system,automatic_tool_calling=False,thinking_config=ThinkingConfig(enable_thinking=False),sampler_config=SamplerConfig(top_k=10,top_p=.8,temperature=.1,seed=2026),max_output_tokens=120) as chat:return str(chat.send_message(Contents(contents))).strip()
        voice=run([Content.AudioBytes(out.read_bytes()),Content.Text("Transcribe este audio en su idioma original.")],"Transcribe fielmente el audio. Devuelve únicamente las palabras escuchadas.")
        image=run([Content.ImageBytes(make_png()),Content.Text("¿De qué color es esta imagen?")],"Responde directamente en español.")
        print("AUDIO_RESPONSE="+voice,flush=True);print("IMAGE_RESPONSE="+image,flush=True)
        voice_ok="quito" in norm(voice) and ("ecuador" in norm(voice) or "buenos dias" in norm(voice))
        image_ok="rojo" in norm(image) or "roja" in norm(image)
        print(f"MULTIMODAL_CHECKS={int(voice_ok)+int(image_ok)}/2",flush=True)
        if not (voice_ok and image_ok):raise SystemExit(1)
