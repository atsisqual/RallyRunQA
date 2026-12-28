# RallyRun QA

Bot de testes automáticos para o RallyRun. Corre no GitHub Actions e controla-se pelo telemóvel.

O bot conduz devagar de propósito: o objetivo é verificar que o jogo funciona, não fazer bons tempos. Usa uma build de staging ou uma conta de teste para as voltas automáticas não entrarem na tabela diária.

## Como correr pelo telemóvel

1. Abre o repositório na app do GitHub (ou em github.com no browser).
2. Vai a **Actions** → **RallyRun QA** → **Run workflow**.
3. Muda o URL se quiseres (escreve `teste` para experimentar com o jogo falso incluído) e carrega em **Run workflow**.
4. Quando acabar, abre a execução e descarrega **relatorio-qa**. Abre o `report.html`, que tem o resultado de cada teste com capturas. O vídeo da sessão está na pasta `video/`.

Um ✗ vermelho na execução quer dizer que pelo menos um teste falhou.

## O que é testado

| Teste | Verifica |
|---|---|
| WebGL disponível | O browser consegue desenhar 3D |
| Carregamento do jogo | O jogo sai do ecrã inicial dentro do tempo limite |
| Câmaras 1–5, C, B | A imagem muda ao trocar de câmara e ao olhar para trás |
| Mudanças Q/E | O HUD reage às mudanças manuais |
| Restart R | O carro volta ao início |
| Volta automática | O bot completa a volta seguindo a estrada (tempo, restarts, % na estrada) |
| Erros na consola | Erros de JavaScript durante a sessão |
| Desempenho e memória | FPS e crescimento da memória |

Estados: **PASS** ok, **WARN** a rever à mão, **FAIL** falhou, **SKIP** não correu porque o jogo não carregou.

## Como o bot conduz

A cada fração de segundo tira uma captura da faixa do ecrã à frente do carro. No arranque aprende a cor da estrada e depois mantém-se no centro dela com A/D. Acelera aos bocados e trava nas curvas fortes. Se sair da estrada ou ficar parado, carrega em R. O fim de volta é detetado quando aparece no ecrã um texto que corresponda a `FINISH_REGEX`.

## Afinações (variáveis de ambiente)

| Variável | Por omissão | Para quê |
|---|---|---|
| `TARGET_URL` | https://rallyrun.io/ | Página a testar |
| `LAPS` | 1 | Voltas automáticas |
| `MAX_LAP_SECONDS` | 240 | Limite por volta |
| `FINISH_REGEX` | `(finish\|finished\|lap time\|best lap\|new best\|result)` | Texto de fim de volta |
| `START_KEYS` | Enter | Teclas para sair do menu |
| `THROTTLE_DUTY` | 0.55 | Fração do tempo com acelerador |
| `LOAD_TIMEOUT_SECONDS` | 90 | Espera máxima pelo carregamento |
| `RECORD_VIDEO` | true | Gravar vídeo |
| `DEBUG` | — | Mostra o que o bot vê a cada passo |

## Correr no computador

```bash
npm ci
npx playwright install chromium
HEADLESS=false npm test
```

## Limitações

- O GitHub Actions não tem placa gráfica e o WebGL corre por software. Os testes funcionais servem, mas os FPS medidos lá não representam um dispositivo real. Se o jogo não arrancar lá, o teste "Carregamento do jogo" falha com essa mensagem.
- A deteção da estrada é por cor. Se a câmara por omissão não mostrar a estrada à frente do carro, ou a estrada tiver a cor da berma, a condução falha. Se o jogo de teste expuser a posição do carro, o bot pode passar a usá-la e fica muito mais fiável.

## App Android (TAS no telemóvel)

O projeto `android/` contém uma app WebView que abre o RallyRun e injeta o painel TAS. Mantém o jogo aberto em primeiro plano enquanto a sequência corre; o Android pode abrandar temporizadores quando a app fica em segundo plano.

A APK debug é compilada pelo workflow **RallyRun Android APK**. No GitHub, abre **Actions** → **RallyRun Android APK**, escolhe **Run workflow** e depois descarrega o artefacto `RallyRun-TAS-Android`. No Android, abre o APK descarregado e autoriza a instalação desta origem se o sistema pedir. Dentro da app, inicia o jogo e usa o botão TAS.
