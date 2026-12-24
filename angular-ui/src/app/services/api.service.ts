import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export interface Product {
  id: number;
  sku: string;
  name: string;
  description: string;
  category: string;
  price: number;
}

export interface InventoryItem {
  id: number;
  sku: string;
  availableQuantity: number;
  reservedQuantity: number;
}

export interface Order {
  id: number;
  orderNumber: string;
  sku: string;
  productName: string;
  quantity: number;
  totalPrice: number;
  status: string;
  createdAt: string;
}

export interface ChatSession {
  id: string;
  title: string;
  createdAt: string;
  updatedAt: string;
}

export interface ChatMessage {
  id?: number;
  sessionId: string;
  role: 'USER' | 'ASSISTANT';
  content: string;
  createdAt?: string;
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly baseUrl = 'http://localhost:8080/api';

  constructor(private http: HttpClient) {}

  getProducts(): Observable<Product[]> {
    return this.http.get<Product[]>(`${this.baseUrl}/products`);
  }

  getInventory(): Observable<InventoryItem[]> {
    return this.http.get<InventoryItem[]>(`${this.baseUrl}/inventory`);
  }

  getOrders(): Observable<Order[]> {
    return this.http.get<Order[]>(`${this.baseUrl}/orders`);
  }

  placeOrder(sku: string, quantity: number): Observable<Order> {
    return this.http.post<Order>(`${this.baseUrl}/orders`, { sku, quantity });
  }

  cancelOrder(orderNumber: string): Observable<Order> {
    return this.http.post<Order>(`${this.baseUrl}/orders/${orderNumber}/cancel`, {});
  }

  getChatSessions(): Observable<ChatSession[]> {
    return this.http.get<ChatSession[]>(`${this.baseUrl}/chat/sessions`);
  }

  createChatSession(): Observable<ChatSession> {
    return this.http.post<ChatSession>(`${this.baseUrl}/chat/sessions`, {});
  }

  deleteChatSession(sessionId: string): Observable<void> {
    return this.http.delete<void>(`${this.baseUrl}/chat/sessions/${sessionId}`);
  }

  getChatMessages(sessionId: string): Observable<ChatMessage[]> {
    return this.http.get<ChatMessage[]>(`${this.baseUrl}/chat/sessions/${sessionId}/messages`);
  }

  sendChatMessage(sessionId: string, message: string): Observable<ChatMessage> {
    return this.http.post<ChatMessage>(`${this.baseUrl}/chat/sessions/${sessionId}/messages`, { message });
  }
}
