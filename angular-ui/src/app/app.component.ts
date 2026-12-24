import { Component, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  ApiService,
  ChatMessage,
  ChatSession,
  InventoryItem,
  Order,
  Product
} from './services/api.service';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './app.component.html',
  styleUrls: ['./app.component.css']
})
export class AppComponent implements OnInit {
  activeTab: 'chat' | 'store' = 'chat';

  sessions: ChatSession[] = [];
  selectedSessionId: string | null = null;
  messages: ChatMessage[] = [];
  promptText = '';
  isSending = false;

  products: Product[] = [];
  inventoryMap: Record<string, InventoryItem> = {};
  orders: Order[] = [];

  quickPrompts = [
    'List all products and their available stock',
    'Order 1 SKU-1001 Wireless Headphones',
    'Show all my orders',
    'What electronics do you have under $100?'
  ];

  constructor(private api: ApiService) {}

  ngOnInit(): void {
    this.loadSessions();
    this.refreshStoreData();
  }

  loadSessions(): void {
    this.api.getChatSessions().subscribe({
      next: (sessions) => {
        this.sessions = sessions;
        if (sessions.length > 0 && !this.selectedSessionId) {
          this.selectSession(sessions[0].id);
        } else if (sessions.length === 0) {
          this.newChat();
        }
      },
      error: (err) => console.error('Failed to load sessions', err)
    });
  }

  newChat(): void {
    this.api.createChatSession().subscribe({
      next: (session) => {
        this.sessions = [session, ...this.sessions];
        this.selectedSessionId = session.id;
        this.messages = [];
      }
    });
  }

  selectSession(sessionId: string): void {
    this.selectedSessionId = sessionId;
    this.api.getChatMessages(sessionId).subscribe({
      next: (msgs) => (this.messages = msgs)
    });
  }

  deleteSession(sessionId: string, event: Event): void {
    event.stopPropagation();
    this.api.deleteChatSession(sessionId).subscribe({
      next: () => {
        this.sessions = this.sessions.filter((s) => s.id !== sessionId);
        if (this.selectedSessionId === sessionId) {
          this.selectedSessionId = null;
          this.messages = [];
          if (this.sessions.length > 0) {
            this.selectSession(this.sessions[0].id);
          } else {
            this.newChat();
          }
        }
      }
    });
  }

  sendPrompt(text?: string): void {
    const content = (text ?? this.promptText).trim();
    if (!content || !this.selectedSessionId || this.isSending) return;

    this.promptText = '';
    this.messages = [
      ...this.messages,
      { sessionId: this.selectedSessionId, role: 'USER', content }
    ];
    this.isSending = true;

    this.api.sendChatMessage(this.selectedSessionId, content).subscribe({
      next: (assistantMsg) => {
        this.messages = [...this.messages, assistantMsg];
        this.isSending = false;
        this.loadSessions();
        this.refreshStoreData();
      },
      error: () => {
        this.messages = [
          ...this.messages,
          {
            sessionId: this.selectedSessionId!,
            role: 'ASSISTANT',
            content: 'Unable to reach AI Chatbot Service. Make sure API Gateway (8080) and microservices are running.'
          }
        ];
        this.isSending = false;
      }
    });
  }

  refreshStoreData(): void {
    this.api.getProducts().subscribe({
      next: (data) => (this.products = data),
      error: () => {}
    });
    this.api.getInventory().subscribe({
      next: (items) => {
        this.inventoryMap = {};
        items.forEach((i) => (this.inventoryMap[i.sku] = i));
      },
      error: () => {}
    });
    this.api.getOrders().subscribe({
      next: (data) => (this.orders = data),
      error: () => {}
    });
  }

  orderOne(sku: string): void {
    this.api.placeOrder(sku, 1).subscribe({
      next: () => this.refreshStoreData()
    });
  }

  cancelOrder(orderNumber: string): void {
    this.api.cancelOrder(orderNumber).subscribe({
      next: () => this.refreshStoreData()
    });
  }
}
