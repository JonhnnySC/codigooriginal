# BiblioTech — Resumo Arquitetural

Documento de referência pra consultar enquanto o projeto é construído. Cada decisão aqui tem um "por quê" e, quando aplicável, o problema que apareceria se tivesse sido feito diferente.

---

## 1. Ponto de partida: por que não é arquitetura em camadas

**O que estava errado:** todas as entidades (`Autor`, `Livro`, `Exemplar`, `Emprestimo`, `Usuario`, `Leitor`) num pacote único `entities`, com `controllers/`, `services/`, `repositories/` também únicos e genéricos.

**Por que isso é um problema, não só estética:** nessa estrutura, nada impede que `EmprestimoService` importe `LivroRepository` diretamente, ou que `AutorRepository` seja chamado de qualquer lugar do sistema. Não existe fronteira — logo não existe forma de o compilador ou um teste te avisar quando você acoplar módulos que não deveriam se conhecer. Com 8 entidades já é difícil rastrear; com 20 vira insustentável, porque toda mudança em uma entidade é uma mudança de risco desconhecido no sistema inteiro.

**Decisão:** Spring Modulith. Convenção: cada pacote direto abaixo do pacote raiz (`br.com.bibliotech.X`) é um módulo detectado automaticamente. `ApplicationModules.of(BibliotechApplication.class).verify()` falha o build se algum módulo acessar classe interna de outro sem passar pela API pública dele.

---

## 2. O teste que decide "isso é módulo ou é sub-pacote interno"

Pergunta usada em cada entidade: **"esse conceito tem ciclo de vida e regra de negócio independentes, ou só existe em função de outro?"**

- `Emprestimo` → tem regra própria (multa, bloqueio, prazo). **Passa.** É módulo.
- `Autor`, `Editora`, `Exemplar`, `BoxLivro` → não fazem sentido sem `Livro`. Um `Autor` sem livro cadastrado é lixo de banco. **Não passam.** Ficam como sub-pacotes internos ao módulo `livro`.

**Por que isso importa:** se `Autor`/`Exemplar` fossem módulos no topo, `livro` teria que expor cada um publicamente pra montar a resposta de "detalhe do livro" — recriando acoplamento espalhado em vários lugares em vez de concentrado em um `LivroService`.

---

## 3. Regra de visibilidade dentro de cada módulo

- **Repository:** sempre `package-private`. Só o `Service` do próprio módulo acessa.
- **Service:** `public`. É a única porta de entrada — a "API" do módulo.
- **Entidade interna** (ex: `Exemplar` dentro de `livro`): `package-private`. Módulos de fora nunca seguram referência direta a ela.
- **DTO em `dto/`:** `public` — é o que efetivamente atravessa a fronteira do módulo.

**Regra de ouro:** módulos se comunicam por **ID + Service público**, nunca expondo a entidade interna. Exemplo: `emprestimo` não importa `Exemplar` — chama `LivroService.reservarExemplarDisponivel(livroId)`, que devolve um ID ou um DTO.

---

## 4. `Usuario` vs `Leitor` — por que não é uma entidade só

Cogitado no início: `Usuario` único com `enum TipoUsuario { BIBLIOTECARIO, LEITOR }`.

**Por que foi descartado:** `Usuario` carrega autenticação (senha, roles, JWT). `Leitor` nunca faz login — é só cadastro (nome, CPF, matrícula). Se fossem a mesma entidade, todo `Leitor` carregaria campos de auth que nunca usa, e toda mudança em `Usuario` (ex: trocar estratégia de hash de senha) arriscaria efeito colateral em `Leitor`, que não tem nada a ver com isso. Ciclo de vida diferente → módulo diferente (`usuario` e `leitor` separados).

---

## 5. Cardinalidade Livro ↔ Autor ↔ Editora — o erro que quase entrou

**Assunção inicial errada:** tratar `Autor` e `Editora` como "a mesma coisa" em termos de relação com `Livro`.

**Por que estava errado:**
- `Autor` ↔ `Livro`: **N:N**. Um autor escreve vários livros; um livro pode ter coautoria (mais de um autor). Precisa de tabela de junção (`livro_autor`).
- `Editora` ↔ `Livro`: **N:1**. Uma editora publica muitos livros, mas cada livro tem **uma única** editora. Não é N:N.

**Problema que teria acontecido:** modelar `Editora` como N:N criaria uma tabela de junção que nunca teria mais de uma linha por livro — estrutura de dados mentindo sobre a regra real, forçando a camada de serviço a reforçar manualmente uma restrição que o modelo já deveria garantir sozinho (ex: validar "só uma editora" em código, quando o banco já devia impedir isso via FK simples). Decisão final: `editora_id` como FK direta em `Livro`, não join table.

---

## 6. `BoxLivro` — N:N com `Livro`, mas só como organização de catálogo

`BoxLivro` é uma coleção de livros (N:N — um livro pode estar em várias boxes, uma box tem vários livros). Existe como agrupamento de navegação/organização do acervo, e também como unidade de empréstimo em lote.

---

## 7. O erro de polimorfismo em `Emprestimo` — e o bug real que ele escondia

**Proposta inicial:** `Emprestimo` referenciando ou `Exemplar` (empréstimo individual) ou `BoxLivro` (empréstimo em lote), via polimorfismo ou FK dupla nullable com discriminador.

**Por que foi rejeitado — não é só complexidade desnecessária, é um bug latente:** `BoxLivro` é uma coleção **mutável** (N:N, dá pra adicionar/remover livro da box a qualquer momento). Se `Emprestimo` apontasse direto pra `BoxLivro` por FK, um bibliotecário editando a composição da box **depois** de um empréstimo já registrado corromperia o histórico — o registro passaria a "mentir" sobre o que foi realmente emprestado naquele momento. Isso quebra auditoria e invalida cálculo de multa retroativo.

**Solução adotada: snapshot via grupo, não polimorfismo.**

- `Emprestimo` **sempre** referencia um `Exemplar` individual (nunca uma box) — sem exceção, sem discriminador.
- Todo `Emprestimo` pertence a um `EmprestimoGrupo` (obrigatório, não nullable — inclusive empréstimo solo é tratado como "grupo de 1 item"). Isso eliminou a bifurcação `if (é box) ... else ...` no `EmprestimoService`, deixando um único caminho de código pra qualquer quantidade de itens.
- Quando alguém empresta uma box inteira, o sistema cria **um `Emprestimo` por `Exemplar` que estava na box naquele momento**, todos vinculados ao mesmo `EmprestimoGrupo`. Isso congela o que foi emprestado, imune a edição posterior da box.
- `EmprestimoGrupo` guarda `boxLivroId` só como rastreabilidade/relatório — não como fonte de verdade pra saber o que foi emprestado.

**Por que essa decisão dependia de uma regra de negócio que precisou ser definida antes de codar:** a modelagem muda dependendo de a devolução ser atômica (a box inteira volta de uma vez) ou parcial (cada exemplar da box pode voltar em data diferente). Definido: **atômica**. Isso permitiu concentrar `dataDevolucaoPrevista`/`dataDevolucaoReal`/multa no `EmprestimoGrupo`, em vez de duplicar essa lógica em cada `Emprestimo` individual.

---

## 8. As duas regras de negócio centrais — onde vivem e por quê

**Bloqueio de novo empréstimo pra leitor com atraso:**
100% interno ao módulo `emprestimo`. Não precisa chamar outro módulo — é uma query no próprio `EmprestimoGrupoRepository` (`existsByLeitorIdAndDataDevolucaoRealIsNullAndDataDevolucaoPrevistaBefore`), chamada em `EmprestimoService.validarNovoEmprestimo()` antes de criar qualquer grupo novo.

**Multa diária por atraso, aplicada à box inteira:**
Calculada uma vez, no `EmprestimoGrupo`, no momento da devolução — `dias de atraso × valor diário × quantidade de exemplares no grupo`. Multiplicar pela quantidade é a implementação literal de "multa por box inteira": atraso penaliza pelo total de itens emprestados juntos, não só um.

---

## 9. Grafo de dependência entre módulos (quem pode chamar quem)

```
auth        → usuario
emprestimo  → leitor
emprestimo  → livro
livro, leitor, usuario  → (não dependem de ninguém — são folhas)
shared      → (não depende de nada; todo mundo pode depender de shared)
```

Grafo acíclico. `shared` só desce (dependência de todos), nunca sobe (não depende de ninguém). Se em algum momento você sentir necessidade de `livro` chamar `emprestimo` ou `leitor` chamar `emprestimo`, é sinal de que a regra de negócio foi colocada no módulo errado — pare e reavalie antes de codar a chamada.

---

## 10. Como saber se você quebrou alguma dessas regras sem perceber

Escrever isso **antes** de continuar adicionando código, não depois:

```java
@Test
void verificaModularidade() {
    ApplicationModules modules = ApplicationModules.of(BibliotechApplication.class);
    modules.verify();
}
```

Esse teste usa ArchUnit por baixo. Ele estoura erro de compilação de teste toda vez que uma classe de um módulo importar algo de dentro de outro módulo sem passar pelo `Service` público dele — é a diferença entre "prometer que vai manter modular" e "o build recusa se não mantiver".

---

## Estrutura final de pacotes

```
br.com.bibliotech
├── BibliotechApplication.java
├── auth/            (login, JWT, security)
├── usuario/         (admin/bibliotecário — autentica)
├── leitor/          (quem empresta — sem login)
├── livro/           (catálogo — dono de autor/, editora/, exemplar/, box/)
├── emprestimo/       (regra de negócio central — dono de EmprestimoGrupo)
└── shared/          (exceções e apoio transversal)
```
