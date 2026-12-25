import {
  AfterViewChecked,
  Component,
  ElementRef,
  OnInit,
  ViewChild
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { DomSanitizer, SafeHtml } from '@angular/platform-browser';
import {
  ApiService,
  ChatMessage,
  ChatSession,
  InventoryItem,
  Order,
  Product
} from './services/api.service';

interface UserProfile {
  name: string;
  handle: string;
  role: string;
}

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './app.component.html',
  styleUrls: ['./app.component.css']
})
export class AppComponent implements OnInit, AfterViewChecked {
  @ViewChild('messagesContainer') private messagesContainer?: ElementRef<HTMLDivElement>;
  private shouldScrollToBottom = false;

  activeTab: 'chat' | 'store' = 'chat';

  currentUser: UserProfile = {
    name: 'Prasad Shinde',
    handle: 'shindeprasad497',
    role: 'Admin'
  };
  showUserMenu = false;
  editUserName = '';
  editUserHandle = '';

  sessions: ChatSession[] = [];
  selectedSessionId: string | null = null;
  messages: ChatMessage[] = [];
  promptText = '';
  isSending = false;
  copiedMessageIndex: number | null = null;

  products: Product[] = [];
  inventoryMap: Record<string, InventoryItem | undefined> = {};
  orders: Order[] = [];

  starterCards = [
    {
      icon: '📦',
      title: 'Live Catalog & Stock',
      prompt: 'List all products and their available stock'
    },
    {
      icon: '🛒',
      title: 'Place an Order',
      prompt: 'Order 1 SKU-1001 Wireless Headphones'
    },
    {
      icon: '📋',
      title: 'Track Orders',
      prompt: 'Show all my orders'
    },
    {
      icon: '💡',
      title: 'Budget Finder',
      prompt: 'What electronics do you have under $100?'
    }
  ];

  constructor(private api: ApiService, private sanitizer: DomSanitizer) {}

  ngOnInit(): void {
    const savedUser = localStorage.getItem('copilot_user');
    if (savedUser) {
      try {
        this.currentUser = JSON.parse(savedUser);
      } catch {
        // Keep default user
      }
    }
    this.editUserName = this.currentUser.name;
    this.editUserHandle = this.currentUser.handle;

    this.loadSessions();
    this.refreshStoreData();
  }

  ngAfterViewChecked(): void {
    if (this.shouldScrollToBottom) {
      this.scrollToBottom();
      this.shouldScrollToBottom = false;
    }
  }

  get userInitials(): string {
    return this.currentUser.name
      .split(' ')
      .filter((p) => p.length > 0)
      .slice(0, 2)
      .map((p) => p[0].toUpperCase())
      .join('') || 'U';
  }

  formatMarkdown(raw: string): SafeHtml {
    if (!raw) return '';
    const escaped = raw
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;');

    const formatted = escaped
      .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
      .replace(/`([^`]+)`/g, '<code>$1</code>')
      .replace(/^\s*[-*]\s+(.+)$/gm, '<div class="md-bullet">• $1</div>')
      .replace(/^\s*(\d+\.)\s+(.+)$/gm, '<div class="md-num"><span class="md-idx">$1</span> $2</div>')
      .replace(/\n/g, '<br>');

    return this.sanitizer.bypassSecurityTrustHtml(formatted);
  }

  copyMessage(content: string, idx: number): void {
    navigator.clipboard?.writeText(content);
    this.copiedMessageIndex = idx;
    setTimeout(() => {
      if (this.copiedMessageIndex === idx) {
        this.copiedMessageIndex = null;
      }
    }, 1500);
  }

  toggleUserMenu(): void {
    this.showUserMenu = !this.showUserMenu;
    if (this.showUserMenu) {
      this.editUserName = this.currentUser.name;
      this.editUserHandle = this.currentUser.handle;
    }
  }

  saveUserProfile(): void {
    const name = this.editUserName.trim();
    const handle = this.editUserHandle.trim();
    if (!name) return;
    this.currentUser = {
      ...this.currentUser,
      name,
      handle: handle || 'user'
    };
    localStorage.setItem('copilot_user', JSON.stringify(this.currentUser));
    this.showUserMenu = false;
  }

  switchTab(tab: 'chat' | 'store'): void {
    this.activeTab = tab;
    if (tab === 'chat') {
      this.shouldScrollToBottom = true;
    } else {
      this.refreshStoreData();
    }
  }

  private scrollToBottom(): void {
    const el = this.messagesContainer?.nativeElement;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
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
        this.shouldScrollToBottom = true;
      }
    });
  }

  selectSession(sessionId: string): void {
    this.selectedSessionId = sessionId;
    this.api.getChatMessages(sessionId).subscribe({
      next: (msgs) => {
        this.messages = msgs;
        this.shouldScrollToBottom = true;
      }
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
      {
        sessionId: this.selectedSessionId,
        role: 'USER',
        content,
        createdAt: new Date().toISOString()
      }
    ];
    this.isSending = true;
    this.shouldScrollToBottom = true;

    this.api.sendChatMessage(this.selectedSessionId, content).subscribe({
      next: (assistantMsg) => {
        this.messages = [...this.messages, assistantMsg];
        this.isSending = false;
        this.shouldScrollToBottom = true;
        this.loadSessions();
        this.refreshStoreData();
      },
      error: () => {
        this.messages = [
          ...this.messages,
          {
            sessionId: this.selectedSessionId!,
            role: 'ASSISTANT',
            content: 'Unable to reach AI Chatbot Service. Make sure API Gateway (8080) and microservices are running.',
            createdAt: new Date().toISOString()
          }
        ];
        this.isSending = false;
        this.shouldScrollToBottom = true;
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
