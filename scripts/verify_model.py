"""Public synthetic quality checks for the exact model shipped by Nexus."""
import sys,re,json,unicodedata
from litert_lm import Engine,Backend,ThinkingConfig,SamplerConfig,Contents,Content
def norm(s):return "".join(x for x in unicodedata.normalize("NFD",s.lower()) if unicodedata.category(x)!="Mn")
system="Eres Nexus, un asistente personal. Responde directamente a la pregunta, con información fiable y en el idioma del usuario. Sé natural, claro, respetuoso y útil. Si no conoces un dato, reconoce la incertidumbre. Para una pregunta breve, responde de manera breve. No inventes datos personales ni explicaciones."
checks=[
("Hola",r"hola|buen|ayud|que tal"),
("¿Cuánto es 17 + 25? Responde con el resultado.",r"\b42\b"),
("¿Cuál es la capital de Ecuador?",r"\bquito\b"),
("Traduce al español: good morning.",r"buenos dias|buen dia"),
("Dame una función en Python llamada doble que devuelva el doble de x.",r"def\s+doble|return\s+x\s*\*\s*2|return\s+2\s*\*\s*x"),
("Explica en dos frases qué es la fotosíntesis.",r"plantas|luz|energia|clorofila")
]
passed=0
with Engine(sys.argv[1],backend=Backend.CPU(thread_count=3),max_num_tokens=2048) as engine:
    for prompt,expected in checks:
        with engine.create_conversation(system_message=system,automatic_tool_calling=False,thinking_config=ThinkingConfig(enable_thinking=False),sampler_config=SamplerConfig(top_k=40,top_p=.92,temperature=.5,seed=2026),max_output_tokens=120) as chat:
            response=str(chat.send_message(prompt)).strip()
            ok=bool(re.search(expected,norm(response))) and len(response)>0
            passed+=ok
            print(json.dumps({"prompt":prompt,"response":response,"passed":ok},ensure_ascii=False),flush=True)
print(f"QUALITY_CHECKS={passed}/{len(checks)}")
if passed < 5:
    raise SystemExit(1)
