from __future__ import annotations

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    mcp_transport: str = Field(default="stdio", alias="MCP_TRANSPORT")
    mcp_host: str = Field(default="127.0.0.1", alias="MCP_HOST")
    mcp_port: int = Field(default=8090, alias="MCP_PORT")
    mcp_path: str = Field(default="/mcp", alias="MCP_PATH")
    mcp_allowed_origins: str = Field(
        default="http://localhost:5173,http://localhost:5174,https://dams5-02.students.polytech.lange.xyz",
        alias="MCP_ALLOWED_ORIGINS",
    )

    gateway_url: str = Field(default="http://localhost:8080", alias="FLOWERSHOP_GATEWAY_URL")
    product_service_url: str = Field(default="", alias="FLOWERSHOP_PRODUCT_SERVICE_URL")
    order_service_url: str = Field(default="", alias="FLOWERSHOP_ORDER_SERVICE_URL")
    user_service_url: str = Field(default="", alias="FLOWERSHOP_USER_SERVICE_URL")

    user_bearer_token: str = Field(default="", alias="FLOWERSHOP_USER_BEARER_TOKEN")
    http_timeout_seconds: float = Field(default=8.0, alias="FLOWERSHOP_HTTP_TIMEOUT_SECONDS")
    default_language: str = Field(default="fr", alias="FLOWERSHOP_DEFAULT_LANGUAGE")

    @property
    def allowed_origins_list(self) -> list[str]:
        origins = [o.strip() for o in self.mcp_allowed_origins.split(",") if o.strip()]
        if any("*" in origin for origin in origins):
            raise ValueError("MCP_ALLOWED_ORIGINS ne doit pas contenir de wildcard '*'.")
        return origins
