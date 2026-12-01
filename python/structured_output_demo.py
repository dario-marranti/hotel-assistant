"""Semana 1: salida estructurada con validación y un reintento.

Convierte una consulta en lenguaje natural en los parámetros de una búsqueda de hotel.
Ajustá SearchRequest al contrato real de tu API hotel-search.

Por defecto habla con Ollama local (http://localhost:11434/v1), sin API key.

Uso:
    python structured_output_demo.py "2 adultos y un niño de 5 años, del 10 al 15 de marzo de 2027, hotel 1234aBc"
"""
import json
import os
import sys
from datetime import date

from openai import OpenAI
from pydantic import BaseModel, Field, ValidationError, model_validator

MODEL = os.getenv("LLM_MODEL", "llama3.1:8b")
BASE_URL = os.getenv("LLM_BASE_URL", "http://localhost:11434/v1")
API_KEY = os.getenv("LLM_API_KEY") or "ollama"  # Ollama ignora el valor, pero el SDK lo exige

SYSTEM = (
    "Extraés parámetros de búsqueda hotelera desde texto en español. "
    "Respondé SOLO con un objeto JSON, sin texto adicional ni bloques de código, con las claves: "
    "hotelId (string), checkIn (YYYY-MM-DD), checkOut (YYYY-MM-DD), ages (lista de enteros con la "
    "edad de cada huésped). Si falta un dato, no lo inventes: devolvé {\"error\": \"<qué falta>\"}."
)


class SearchRequest(BaseModel):
    hotel_id: str = Field(alias="hotelId", min_length=1)
    check_in: date = Field(alias="checkIn")
    check_out: date = Field(alias="checkOut")
    ages: list[int] = Field(min_length=1)

    @model_validator(mode="after")
    def _dates_are_ordered(self):
        if self.check_out <= self.check_in:
            raise ValueError("checkOut debe ser posterior a checkIn")
        return self


def strip_code_fences(text: str) -> str:
    """Los modelos chicos suelen envolver el JSON en ```json ... ``` aunque se les pida que no."""
    text = text.strip()
    if text.startswith("```"):
        text = text.split("\n", 1)[-1]
        text = text.rsplit("```", 1)[0]
    return text.strip()


def ask(client: OpenAI, messages: list[dict]) -> str:
    response = client.chat.completions.create(
        model=MODEL,
        max_tokens=300,
        temperature=0,
        messages=[{"role": "system", "content": SYSTEM}] + messages,
    )
    return response.choices[0].message.content or ""


def extract(query: str) -> SearchRequest:
    client = OpenAI(base_url=BASE_URL, api_key=API_KEY)
    messages = [{"role": "user", "content": query}]
    last_error = None
    for attempt in (1, 2):
        raw = ask(client, messages)
        try:
            data = json.loads(strip_code_fences(raw))
            if "error" in data:
                raise SystemExit(f"Falta información: {data['error']}")
            return SearchRequest.model_validate(data)
        except (json.JSONDecodeError, ValidationError) as e:
            last_error = e
            print(f"[intento {attempt}] salida inválida: {e}", file=sys.stderr)
            messages += [
                {"role": "assistant", "content": raw},
                {"role": "user", "content": f"Tu respuesta no es válida: {e}. Corregila y respondé solo con el JSON."},
            ]
    raise SystemExit(f"No se pudo obtener una salida válida: {last_error}")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    print(extract(" ".join(sys.argv[1:])).model_dump_json(by_alias=True, indent=2))
