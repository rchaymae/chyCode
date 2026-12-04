"""Builds the Strands model from the settings the Java backend sends with each run."""

from __future__ import annotations

import os
from typing import Any

from strands.models import Model


def build_model(settings: dict[str, Any]) -> Model:
    """Same providers and fields as chyCode's Settings page.

    Credentials never come from this repository:
    - bedrock: the AWS default credential chain (AWS_PROFILE, ~/.aws, SSO, env vars, IAM role).
      The "baseUrl" field holds the AWS region, as on the Settings page.
    - openai / anthropic: the key saved in Settings, sent by the local backend for this run only.
    - ollama: no key.
    """
    provider = (settings.get("provider") or "ollama").lower()
    model_id = settings.get("model") or ""
    base_url = (settings.get("baseUrl") or "").strip()
    api_key = settings.get("apiKey") or ""
    if not model_id:
        raise ValueError("No model is set. Choose one in chyCode's Settings page.")

    if provider == "ollama":
        from strands.models.ollama import OllamaModel

        return OllamaModel(base_url or "http://localhost:11434", model_id=model_id, temperature=0.2)

    if provider == "bedrock":
        import boto3
        from strands.models.bedrock import BedrockModel

        region = base_url or os.environ.get("AWS_REGION") or "us-east-1"
        profile = os.environ.get("CHYCODE_AWS_PROFILE") or None
        session = boto3.Session(profile_name=profile, region_name=region)
        return BedrockModel(boto_session=session, model_id=model_id, temperature=0.2)

    if provider == "anthropic":
        from strands.models.anthropic import AnthropicModel

        client_args: dict[str, Any] = {"api_key": api_key}
        if base_url:
            client_args["base_url"] = base_url
        return AnthropicModel(client_args=client_args, model_id=model_id, max_tokens=8192)

    if provider == "openai":
        from strands.models.openai import OpenAIModel

        client_args = {"api_key": api_key}
        if base_url:
            client_args["base_url"] = base_url
        return OpenAIModel(client_args=client_args, model_id=model_id)

    raise ValueError(f"Unknown provider: {provider}")
