export interface MqttBrokerConfig {
  broker: { host: string; port: number };
  clientId: string;
  qos: number;
  useTls: boolean;
  username: string;
  password: string;
  delayInterval: number;
  autoStart: boolean;
}

export interface MqttTopicsConfig {
  topics: string[];
}

export interface MqttOutboundConfig {
  enabled: boolean;
  broker: { host: string; port: number };
  clientId: string;
  qos: number;
  useTls: boolean;
  delayInterval: number;
  username?: string;
  password?: string;
}

export interface PegelhubCoreConfig {
  baseUrl: string;
  authentication: {
    tokenUrl: string;
    clientId: string;
    clientSecret: string;
  };
  timeSeriesMappings: Record<string, string>;
}
