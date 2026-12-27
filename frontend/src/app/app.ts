import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';

export interface Mensagem {
  mensagem: string;
  versao: string;
}

@Component({
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  // Caminho relativo: quem repassa /api para o backend e o proxy (local) ou o Nginx
  protected readonly resposta = httpResource<Mensagem>(() => '/api/mensagem');
}
