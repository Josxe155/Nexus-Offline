"""Text-only inference on the same compact profile used by a 4 GB phone."""
import re,sys,resource
from litert_lm import Engine,Backend,SamplerConfig,ThinkingConfig
tests=[("Hola","hola|ayud"),("¿Cuánto es 17 más 25? Solo el resultado.",r"\b42\b"),("¿Cuál es la capital de Ecuador?","quito")]
count=0
with Engine(sys.argv[1],backend=Backend.CPU(thread_count=2),max_num_tokens=1024) as model:
    for prompt,expected in tests:
        with model.create_conversation(system_message="Eres Nexus. Responde de forma clara, directa y en el idioma del usuario.",thinking_config=ThinkingConfig(enable_thinking=False),sampler_config=SamplerConfig(top_k=40,top_p=.92,temperature=.5,seed=2026),max_output_tokens=160,automatic_tool_calling=False) as chat:
            reply=str(chat.send_message(prompt)).strip()
            ok=bool(re.search(expected,reply.lower()));count+=ok
            print("COMPACT",prompt,repr(reply),ok,flush=True)
print("COMPACT_CHECKS=%d/%d"% (count,len(tests)))
print("LINUX_PEAK_RSS_MIB=%.2f"%(resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024))
assert count==len(tests)
