"""Weather for several cities must be looked up together, not one after another."""

import asyncio

from app import weather_client


def test_multi_hub_weather_runs_lookups_together(monkeypatch):
    running = 0
    most_at_once = 0

    async def fake_lookup(city, lat=None, lng=None, target_date=None):
        nonlocal running, most_at_once
        running += 1
        most_at_once = max(most_at_once, running)
        await asyncio.sleep(0)
        running -= 1
        return f"weather for {city}"

    monkeypatch.setattr(weather_client, "get_hub_weather", fake_lookup)
    result = asyncio.run(weather_client.get_multi_hub_weather(["Ella", "Kandy", "Galle", "Ella"]))

    assert most_at_once == 3
    assert result == {c: f"weather for {c}" for c in ["Ella", "Kandy", "Galle"]}
