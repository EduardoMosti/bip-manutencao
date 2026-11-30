package com.bip.manutencao.data;

import com.bip.manutencao.model.Chamado;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Repository: a classe que conversa com a coleção "chamados" do Firestore (US-02 a US-05 e US-12).
 *
 * Ela também tem a busca de máquina pelo código do QR. Ficou aqui, e não no
 * MaquinaRepository (US-01), para não mexer no arquivo de outra história
 * e evitar conflito de merge.
 *
 * Lembrete do curso: o Firestore é ASSÍNCRONO. O resultado só existe
 * dentro do listener da Task, nunca na linha seguinte.
 */
public class ChamadoRepository {

    private static final String COLECAO_CHAMADOS = "chamados";
    private static final String COLECAO_MAQUINAS = "maquinas";
    private static final String COLECAO_USUARIOS = "usuarios";

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    /**
     * Busca uma máquina pelo código lido no QR (o código é o ID do documento).
     *
     * O resultado é um DocumentSnapshot que pode vir:
     *  - null: o código é inválido (vazio ou com "/", que o Firestore não aceita);
     *  - com exists() == false: não existe máquina com esse código.
     * Nos dois casos a tela deve avisar "máquina não encontrada".
     */
    public Task<DocumentSnapshot> buscarMaquina(String codigo) {
        if (codigo == null || codigo.trim().isEmpty() || codigo.contains("/")) {
            return Tasks.forResult(null);
        }
        return db.collection(COLECAO_MAQUINAS).document(codigo.trim()).get();
    }

    /**
     * Grava um chamado novo com status "aberto".
     *
     * O Chamado recebido precisa ter: maquinaId, maquinaNome, descricao,
     * prioridade e abertoPor (uid). Se abertoPorNome vier preenchido (ex.: o
     * e-mail), ele só é usado quando o nome não for encontrado em usuarios/{uid}.
     *
     * Por que serverTimestamp()? O horário vem do servidor do Firebase, igual
     * para todos os aparelhos, e não do relógio do celular, que pode estar errado.
     *
     * Por que o ID é automático (document() sem argumento)? Dois operadores podem
     * abrir chamado da mesma máquina; cada chamado precisa de um ID único.
     */
    public Task<Void> abrir(Chamado chamado) {
        DocumentReference usuarioRef =
                db.collection(COLECAO_USUARIOS).document(chamado.getAbertoPor());

        return usuarioRef.get().continueWithTask(tarefaUsuario -> {
            // 1) Descobre o nome de quem abre (o e-mail é o plano B)
            String nome = chamado.getAbertoPorNome();
            if (tarefaUsuario.isSuccessful() && tarefaUsuario.getResult() != null) {
                String nomeGravado = tarefaUsuario.getResult().getString("nome");
                if (nomeGravado != null && !nomeGravado.trim().isEmpty()) {
                    nome = nomeGravado;
                }
            }

            // 2) Monta só os campos que o operador grava
            Map<String, Object> dados = new HashMap<>();
            dados.put("maquinaId", chamado.getMaquinaId());
            dados.put("maquinaNome", chamado.getMaquinaNome());
            dados.put("descricao", chamado.getDescricao());
            dados.put("prioridade", chamado.getPrioridade());
            dados.put("status", Chamado.STATUS_ABERTO);
            dados.put("abertoPor", chamado.getAbertoPor());
            dados.put("abertoPorNome", nome);
            dados.put("abertoEm", FieldValue.serverTimestamp());

            // US-14: área e habilidades só são gravadas quando o operador informou
            if (chamado.getArea() != null && !chamado.getArea().isEmpty()) {
                dados.put("area", chamado.getArea());
            }
            if (chamado.getHabilidades() != null && !chamado.getHabilidades().isEmpty()) {
                dados.put("habilidades", chamado.getHabilidades());
            }

            // 3) Grava em chamados/{id automático}
            return db.collection(COLECAO_CHAMADOS).document().set(dados);
        });
    }

    // ------------------------------------------------------------------
    // US-03 (C3): fila de chamados abertos em tempo real
    // ------------------------------------------------------------------

    /** Interface de retorno da fila em tempo real (a Activity implementa). */
    public interface OnChamadosListener {
        void onLista(List<Chamado> chamados);
        void onErro(Exception erro);
    }

    /**
     * Fica "ouvindo" os chamados com status "aberto" (snapshot listener - NC2).
     * Quando um operador abre um chamado em outro aparelho, o callback roda de novo
     * com a lista atualizada, sem o técnico recarregar a tela.
     *
     * Ordem da fila: prioridade alta primeiro e, na mesma prioridade, o mais antigo
     * primeiro. A ordenação é feita aqui, no código, e não no Firestore, porque:
     *  - "prioridade" é texto, e em ordem alfabética "baixa" viria antes de "media";
     *  - ordenar por dois campos no servidor exigiria criar um índice no console.
     * Como a fila só tem chamados abertos, a lista é pequena e ordenar aqui é simples.
     *
     * @return o registro do listener. A Activity DEVE chamar remove() no onStop,
     *         senão o listener continua rodando com a tela fechada (vazamento).
     */
    public ListenerRegistration ouvirFila(OnChamadosListener callback) {
        return db.collection(COLECAO_CHAMADOS)
                .whereEqualTo("status", Chamado.STATUS_ABERTO)
                .addSnapshotListener((snapshot, erro) -> {
                    if (erro != null || snapshot == null) {
                        callback.onErro(erro);
                        return;
                    }
                    List<Chamado> fila = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        // ESTIMATE: se o horário do servidor ainda não chegou, usa uma estimativa
                        Chamado chamado = doc.toObject(Chamado.class,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (chamado != null) {
                            fila.add(chamado);
                        }
                    }
                    Collections.sort(fila, COMPARADOR_FILA);
                    callback.onLista(fila);
                });
    }

    /** Alta (3) vem antes de média (2) e de baixa (1). */
    private static int pesoPrioridade(String prioridade) {
        if (Chamado.PRIORIDADE_ALTA.equals(prioridade)) {
            return 3;
        } else if (Chamado.PRIORIDADE_MEDIA.equals(prioridade)) {
            return 2;
        } else if (Chamado.PRIORIDADE_BAIXA.equals(prioridade)) {
            return 1;
        }
        return 0;
    }

    /** Horário de abertura em milissegundos; sem horário, vai para o fim da fila. */
    private static long milissegundos(Chamado chamado) {
        return chamado.getAbertoEm() == null
                ? Long.MAX_VALUE
                : chamado.getAbertoEm().toDate().getTime();
    }

    /** Critério da fila: maior prioridade primeiro; empatou, o mais antigo primeiro. */
    private static final Comparator<Chamado> COMPARADOR_FILA = (a, b) -> {
        int porPrioridade = Integer.compare(
                pesoPrioridade(b.getPrioridade()), pesoPrioridade(a.getPrioridade()));
        if (porPrioridade != 0) {
            return porPrioridade;
        }
        return Long.compare(milissegundos(a), milissegundos(b));
    };

    // ------------------------------------------------------------------
    // US-04 (C4): assumir chamado com transação
    // ------------------------------------------------------------------

    /**
     * O técnico assume um chamado aberto: o status vira "em_atendimento" com o
     * uid e o nome dele.
     *
     * Por que transação (runTransaction)?
     * Dois técnicos podem tocar em "Assumir" quase ao mesmo tempo. Na transação,
     * o Firestore lê o chamado e grava numa operação só (atômica). Se outro técnico
     * gravar antes, o Firestore repete a transação, ela lê o status já
     * "em_atendimento" e é cancelada. Assim só UM técnico consegue assumir.
     *
     * Se o chamado não estiver mais aberto, a Task falha com
     * FirebaseFirestoreException código OUT_OF_RANGE, e a mensagem da
     * exceção traz o nome de quem já está atendendo (para a tela mostrar).
     *
     * @param chamadoId   ID do documento em chamados/{id}
     * @param tecnicoUid  uid do técnico logado
     * @param nomeReserva nome usado se não houver "nome" em usuarios/{uid} (ex.: o e-mail)
     */
    public Task<Void> assumir(String chamadoId, String tecnicoUid, String nomeReserva) {
        return assumir(chamadoId, tecnicoUid, nomeReserva, 0);
    }

    /**
     * US-11: igual ao assumir acima, mas também grava a previsão de chegada
     * (agora + minutos). Com minutosPrevisao = 0, nenhuma previsão é gravada.
     */
    public Task<Void> assumir(String chamadoId, String tecnicoUid, String nomeReserva,
                              int minutosPrevisao) {
        DocumentReference chamadoRef = db.collection(COLECAO_CHAMADOS).document(chamadoId);
        DocumentReference usuarioRef = db.collection(COLECAO_USUARIOS).document(tecnicoUid);

        // 1) Descobre o nome do técnico (fora da transação: é só leitura do perfil)
        return usuarioRef.get().continueWithTask(tarefaUsuario -> {
            String nome = nomeReserva;
            if (tarefaUsuario.isSuccessful() && tarefaUsuario.getResult() != null) {
                String nomeGravado = tarefaUsuario.getResult().getString("nome");
                if (nomeGravado != null && !nomeGravado.trim().isEmpty()) {
                    nome = nomeGravado;
                }
            }
            final String nomeTecnico = nome;

            // 2) Transação: lê o chamado e só grava se ele ainda estiver aberto
            return db.runTransaction((Transaction.Function<Void>) transacao -> {
                DocumentSnapshot atual = transacao.get(chamadoRef);

                if (!atual.exists()) {
                    throw new FirebaseFirestoreException("Chamado não encontrado",
                            FirebaseFirestoreException.Code.NOT_FOUND);
                }
                if (!Chamado.STATUS_ABERTO.equals(atual.getString("status"))) {
                    // Já assumido (ou encerrado): cancela sem gravar nada.
                    String quem = atual.getString("tecnicoNome");
                    throw new FirebaseFirestoreException(quem != null ? quem : "",
                            FirebaseFirestoreException.Code.OUT_OF_RANGE);
                }

                // Só os campos que a regra "assumir()" do firestore.rules permite
                Map<String, Object> mudancas = new HashMap<>();
                mudancas.put("status", Chamado.STATUS_EM_ATENDIMENTO);
                mudancas.put("tecnicoUid", tecnicoUid);
                mudancas.put("tecnicoNome", nomeTecnico);
                mudancas.put("assumidoEm", FieldValue.serverTimestamp());
                // US-11: previsão de chegada que o operador acompanha
                if (minutosPrevisao > 0) {
                    long chegada = System.currentTimeMillis() + minutosPrevisao * 60_000L;
                    mudancas.put("previsaoChegada", new Timestamp(new Date(chegada)));
                }
                transacao.update(chamadoRef, mudancas);
                return null;
            });
        });
    }

    // ------------------------------------------------------------------
    // US-05 (C5): atendimentos do técnico e encerramento do chamado
    // ------------------------------------------------------------------

    /**
     * Texto que vai na mensagem da exceção quando o chamado já não está "em_atendimento"
     * (por exemplo, já foi encerrado). A tela compara com este valor para escolher o aviso.
     */
    public static final String JA_ENCERRADO = "__ja_encerrado__";

    /**
     * Fica "ouvindo" os chamados que ESTE técnico assumiu e ainda não encerrou
     * (snapshot listener - NC2). É a lista de onde o técnico escolhe qual encerrar.
     *
     * Por que existe? O chamado assumido sai da fila (US-03 só mostra "aberto"),
     * então o técnico precisa de outro lugar para achá-lo de novo.
     *
     * Dois filtros de igualdade (status + tecnicoUid) não exigem índice composto.
     * A ordem (o mais antigo assumido primeiro) é feita aqui no código, como na fila.
     *
     * @return o registro do listener. A Activity DEVE chamar remove() no onStop.
     */
    public ListenerRegistration ouvirMeusAtendimentos(String tecnicoUid,
                                                      OnChamadosListener callback) {
        return db.collection(COLECAO_CHAMADOS)
                .whereEqualTo("status", Chamado.STATUS_EM_ATENDIMENTO)
                .whereEqualTo("tecnicoUid", tecnicoUid)
                .addSnapshotListener((snapshot, erro) -> {
                    if (erro != null || snapshot == null) {
                        callback.onErro(erro);
                        return;
                    }
                    List<Chamado> lista = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Chamado chamado = doc.toObject(Chamado.class,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (chamado != null) {
                            lista.add(chamado);
                        }
                    }
                    Collections.sort(lista, COMPARADOR_ATENDIMENTO);
                    callback.onLista(lista);
                });
    }

    /** Horário em que o técnico assumiu, em milissegundos; sem horário, vai para o fim. */
    private static long milissegundosAssumido(Chamado chamado) {
        return chamado.getAssumidoEm() == null
                ? Long.MAX_VALUE
                : chamado.getAssumidoEm().toDate().getTime();
    }

    private static final Comparator<Chamado> COMPARADOR_ATENDIMENTO = (a, b) ->
            Long.compare(milissegundosAssumido(a), milissegundosAssumido(b));

    /**
     * O técnico encerra um chamado que ele assumiu: o status vira "encerrado" e
     * o app grava a solução e a data de fechamento (fechadoEm) ao lado de abertoEm.
     * A diferença entre fechadoEm e abertoEm é o tempo de parada (usado na US-06).
     *
     * Por que transação? Para ler e gravar numa operação só: se o chamado mudou
     * enquanto o técnico digitava (já encerrado, ou de outro técnico), nada é gravado.
     *
     * Quando a transação é cancelada, a Task falha com FirebaseFirestoreException:
     *  - NOT_FOUND: o chamado não existe mais;
     *  - OUT_OF_RANGE com mensagem JA_ENCERRADO: já não está em atendimento;
     *  - OUT_OF_RANGE com outra mensagem: é o nome do técnico que está atendendo
     *    (o chamado é de outro técnico, então este app não permite encerrar).
     *
     * Só 3 campos são gravados, exatamente os que a regra "encerrar()" do
     * firestore.rules permite: status, solucao e fechadoEm.
     *
     * @param chamadoId  ID do documento em chamados/{id}
     * @param tecnicoUid uid do técnico logado
     * @param solucao    o que foi feito (a tela já validou que não está vazio)
     */
    public Task<Void> encerrar(String chamadoId, String tecnicoUid, String solucao) {
        DocumentReference chamadoRef = db.collection(COLECAO_CHAMADOS).document(chamadoId);
        final String textoSolucao = solucao == null ? "" : solucao.trim();

        return db.runTransaction((Transaction.Function<Void>) transacao -> {
            DocumentSnapshot atual = transacao.get(chamadoRef);

            if (!atual.exists()) {
                throw new FirebaseFirestoreException("Chamado não encontrado",
                        FirebaseFirestoreException.Code.NOT_FOUND);
            }
            if (!Chamado.STATUS_EM_ATENDIMENTO.equals(atual.getString("status"))) {
                throw new FirebaseFirestoreException(JA_ENCERRADO,
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }
            if (!tecnicoUid.equals(atual.getString("tecnicoUid"))) {
                // Assumido por outro técnico: não permite e diz quem está atendendo
                String quem = atual.getString("tecnicoNome");
                throw new FirebaseFirestoreException(quem != null ? quem : "",
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }

            Map<String, Object> mudancas = new HashMap<>();
            mudancas.put("status", Chamado.STATUS_ENCERRADO);
            mudancas.put("solucao", textoSolucao);
            mudancas.put("fechadoEm", FieldValue.serverTimestamp());
            transacao.update(chamadoRef, mudancas);
            return null;
        });
    }

    // ------------------------------------------------------------------
    // US-12: o operador assina o encerramento com a matrícula lida no QR
    // ------------------------------------------------------------------

    // Recusas de regra de negócio usam OUT_OF_RANGE de propósito. O SDK do Firestore repete a
    // transação (com espera crescente, por dezenas de segundos) quando ela falha com
    // FAILED_PRECONDITION ou ALREADY_EXISTS; OUT_OF_RANGE não é repetido, então a recusa
    // aparece na hora. As telas tratam este mesmo código.

    // Mensagens-código das recusas (a tela troca cada uma por um texto em português)
    public static final String ASSINATURA_OUTRA_MATRICULA = "__outra_matricula__";
    public static final String ASSINATURA_SEM_MATRICULA = "__sem_matricula__";
    public static final String ASSINATURA_JA_ASSINADO = "__ja_assinado__";
    public static final String ASSINATURA_NAO_ENCERRADO = "__nao_encerrado__";

    /**
     * Fica "ouvindo" os chamados que ESTE operador abriu, que já foram encerrados pelo
     * técnico e ainda não foram assinados (snapshot listener - NC2).
     *
     * Dois filtros de igualdade (abertoPor + status) não exigem índice composto.
     * Quem ainda não tem assinatura é separado aqui no código, porque o Firestore não
     * filtra por "campo que não existe". O mais antigo encerrado aparece primeiro.
     *
     * @return o registro do listener. A Activity DEVE chamar remove() no onStop.
     */
    public ListenerRegistration ouvirAguardandoAssinatura(String operadorUid,
                                                          OnChamadosListener callback) {
        return db.collection(COLECAO_CHAMADOS)
                .whereEqualTo("abertoPor", operadorUid)
                .whereEqualTo("status", Chamado.STATUS_ENCERRADO)
                .addSnapshotListener((snapshot, erro) -> {
                    if (erro != null || snapshot == null) {
                        callback.onErro(erro);
                        return;
                    }
                    List<Chamado> lista = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Chamado chamado = doc.toObject(Chamado.class,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                        if (chamado != null && chamado.getAssinadoEm() == null) {
                            lista.add(chamado);
                        }
                    }
                    Collections.sort(lista, COMPARADOR_ASSINATURA);
                    callback.onLista(lista);
                });
    }

    /** Horário do encerramento, em milissegundos; sem horário, vai para o fim. */
    private static long milissegundosFechado(Chamado chamado) {
        return chamado.getFechadoEm() == null
                ? Long.MAX_VALUE
                : chamado.getFechadoEm().toDate().getTime();
    }

    private static final Comparator<Chamado> COMPARADOR_ASSINATURA = (a, b) ->
            Long.compare(milissegundosFechado(a), milissegundosFechado(b));

    /**
     * O operador assina o encerramento: compara a matrícula lida no QR com a matrícula
     * cadastrada em usuarios/{uid} e, se forem iguais, grava assinaturaMatricula e
     * assinadoEm (horário do servidor) no chamado.
     *
     * Por que transação? Para ler o chamado e a matrícula e gravar numa operação só:
     * se algo mudou no meio (já assinado, por exemplo), nada é gravado.
     *
     * A matrícula do usuário é cadastrada pelo grupo no console (como o perfil): o app
     * nunca a grava e as regras do Firestore impedem o usuário de alterá-la.
     *
     * Quando a transação é cancelada, a Task falha com FirebaseFirestoreException:
     *  - NOT_FOUND: o chamado não existe mais;
     *  - PERMISSION_DENIED: o chamado não é deste operador;
     *  - OUT_OF_RANGE com uma das mensagens ASSINATURA_*: o motivo da recusa
     *    (QR de outra matrícula, operador sem matrícula, já assinado, não encerrado).
     *
     * Só 2 campos são gravados, exatamente os que a regra "assinar()" do firestore.rules
     * permite: assinaturaMatricula e assinadoEm.
     *
     * @param chamadoId     ID do documento em chamados/{id}
     * @param operadorUid   uid do operador logado
     * @param matriculaLida texto lido no QR
     */
    public Task<Void> assinar(String chamadoId, String operadorUid, String matriculaLida) {
        DocumentReference chamadoRef = db.collection(COLECAO_CHAMADOS).document(chamadoId);
        DocumentReference usuarioRef = db.collection(COLECAO_USUARIOS).document(operadorUid);
        final String lida = matriculaLida == null ? "" : matriculaLida.trim();

        return db.runTransaction((Transaction.Function<Void>) transacao -> {
            // Primeiro as leituras, depois a gravação (regra das transações)
            DocumentSnapshot chamado = transacao.get(chamadoRef);
            if (!chamado.exists()) {
                throw new FirebaseFirestoreException("Chamado não encontrado",
                        FirebaseFirestoreException.Code.NOT_FOUND);
            }
            if (!operadorUid.equals(chamado.getString("abertoPor"))) {
                throw new FirebaseFirestoreException("Chamado de outro operador",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED);
            }
            if (!Chamado.STATUS_ENCERRADO.equals(chamado.getString("status"))) {
                throw new FirebaseFirestoreException(ASSINATURA_NAO_ENCERRADO,
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }
            if (chamado.get("assinadoEm") != null) {
                throw new FirebaseFirestoreException(ASSINATURA_JA_ASSINADO,
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }

            DocumentSnapshot usuario = transacao.get(usuarioRef);
            String cadastrada = usuario.getString("matricula");
            if (cadastrada == null || cadastrada.trim().isEmpty()) {
                throw new FirebaseFirestoreException(ASSINATURA_SEM_MATRICULA,
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }
            if (!cadastrada.trim().equals(lida)) {
                // QR de outra pessoa: recusa e NÃO grava nada
                throw new FirebaseFirestoreException(ASSINATURA_OUTRA_MATRICULA,
                        FirebaseFirestoreException.Code.OUT_OF_RANGE);
            }

            Map<String, Object> mudancas = new HashMap<>();
            mudancas.put("assinaturaMatricula", cadastrada); // igual ao cadastro (as regras conferem)
            mudancas.put("assinadoEm", FieldValue.serverTimestamp());
            transacao.update(chamadoRef, mudancas);
            return null;
        });
    }
}
