import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  MqttBrokerConfig,
  MqttTopicsConfig,
  MqttOutboundConfig,
  PegelhubCoreConfig,
} from './config.types';

const API = '/api/config';

@Injectable({ providedIn: 'root' })
export class ConfigService {
  private readonly http = inject(HttpClient);

  getMqttBroker(): Observable<MqttBrokerConfig> {
    return this.http.get<MqttBrokerConfig>(`${API}/mqtt-broker`);
  }

  saveMqttBroker(config: MqttBrokerConfig): Observable<void> {
    return this.http.put<void>(`${API}/mqtt-broker`, config);
  }

  uploadMqttBroker(file: File): Observable<void> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<void>(`${API}/mqtt-broker/upload`, formData);
  }

  getMqttTopics(): Observable<MqttTopicsConfig> {
    return this.http.get<MqttTopicsConfig>(`${API}/mqtt-topics`);
  }

  saveMqttTopics(config: MqttTopicsConfig): Observable<void> {
    return this.http.put<void>(`${API}/mqtt-topics`, config);
  }

  uploadMqttTopics(file: File): Observable<void> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<void>(`${API}/mqtt-topics/upload`, formData);
  }

  getMqttOutbound(): Observable<MqttOutboundConfig> {
    return this.http.get<MqttOutboundConfig>(`${API}/mqtt-outbound`);
  }

  saveMqttOutbound(config: MqttOutboundConfig): Observable<void> {
    return this.http.put<void>(`${API}/mqtt-outbound`, config);
  }

  uploadMqttOutbound(file: File): Observable<void> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<void>(`${API}/mqtt-outbound/upload`, formData);
  }

  getPegelhubCore(): Observable<PegelhubCoreConfig> {
    return this.http.get<PegelhubCoreConfig>(`${API}/pegelhub-core`);
  }

  savePegelhubCore(config: PegelhubCoreConfig): Observable<void> {
    return this.http.put<void>(`${API}/pegelhub-core`, config);
  }

  uploadPegelhubCore(file: File): Observable<void> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<void>(`${API}/pegelhub-core/upload`, formData);
  }
}
