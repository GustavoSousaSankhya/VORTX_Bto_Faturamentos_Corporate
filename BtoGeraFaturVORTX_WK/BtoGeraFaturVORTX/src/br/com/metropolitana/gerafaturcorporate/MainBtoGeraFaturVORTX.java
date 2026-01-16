package br.com.metropolitana.gerafaturcorporate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;

import com.sankhya.util.TimeUtils;

import br.com.sankhya.extensions.actionbutton.AcaoRotinaJava;
import br.com.sankhya.extensions.actionbutton.ContextoAcao;
import br.com.sankhya.extensions.actionbutton.Registro;
import br.com.sankhya.jape.EntityFacade;
import br.com.sankhya.jape.core.JapeSession;
import br.com.sankhya.jape.core.JapeSession.SessionHandle;
import br.com.sankhya.jape.sql.NativeSql;
import br.com.sankhya.jape.vo.DynamicVO;
import br.com.sankhya.jape.vo.PrePersistEntityState;
import br.com.sankhya.jape.wrapper.JapeFactory;
import br.com.sankhya.jape.wrapper.JapeWrapper;
import br.com.sankhya.modelcore.PlatformService;
import br.com.sankhya.modelcore.PlatformServiceFactory;
import br.com.sankhya.modelcore.auth.AuthenticationInfo;
import br.com.sankhya.modelcore.comercial.BarramentoRegra;
import br.com.sankhya.modelcore.comercial.CentralFaturamento;
import br.com.sankhya.modelcore.comercial.ComercialUtils;
import br.com.sankhya.modelcore.comercial.ConfirmacaoNotaHelper;
import br.com.sankhya.modelcore.comercial.centrais.CACHelper;
import br.com.sankhya.modelcore.comercial.impostos.ImpostosHelpper;
import br.com.sankhya.modelcore.util.DynamicEntityNames;
import br.com.sankhya.modelcore.util.EntityFacadeFactory;
import br.com.sankhya.platform.services.ConfirmacaoNotaService;
import br.com.sankhya.ws.ServiceContext;

public class MainBtoGeraFaturVORTX implements AcaoRotinaJava{
	
    static JapeWrapper servicosDAO = JapeFactory.dao(DynamicEntityNames.SERVICO);
	static JapeWrapper usuDAO = JapeFactory.dao(DynamicEntityNames.USUARIO);
	
	@Override
	public void doAction(ContextoAcao ctx) throws Exception {

		Registro[] linhas = ctx.getLinhas();
		BigDecimal codUsu = usuDAO.findByPK(ctx.getUsuarioLogado()).asBigDecimal("CODUSU");

		for (Registro linha : linhas) {


			if (deveGerarContrato(linha) && linha.getCampo("NROCONTRATO") == null) {
				validaContratos(linha);
				gerarContrato(linha, codUsu);
			}

			if (deveGerarNota(linha) && linha.getCampo("NUMNOTA") == null) {
				validaNotas(linha);
				gerarNota(linha, codUsu);

			}
			linha.setCampo("DTFATUR", TimeUtils.getNow());
			linha.setCampo("CODUSUFATUR", codUsu);

		}
		ctx.setMensagemRetorno("Faturamento(s) gerados com sucesso!");

	}
    
    private void gerarNota(Registro linha, BigDecimal codUsu) throws Exception {
    	 try {
    			EntityFacade dwfFacade = EntityFacadeFactory.getDWFFacade();
    			ServiceContext sctx = new ServiceContext(null);		
    			sctx.setAutentication(AuthenticationInfo.getCurrent());
    			sctx.makeCurrent();
    			
            	CACHelper cacHelper = new CACHelper();
         		DynamicVO nunotaModeloVO = null;
         		DynamicVO tipnegVO = ComercialUtils.getTipoNegociacao(new BigDecimal(12));
         		BigDecimal codEmpresa = linha.getCampo("UNIDADENEGOCIO") == null ? new BigDecimal(28) : (BigDecimal) linha.getCampo("UNIDADENEGOCIO");
         		BigDecimal codServico = retornaServico((BigDecimal) linha.getCampo("CODSERVCORP"));
         		
         		if(linha.getCampo("DTPRIMEIROFATUR") != null) {
         			DynamicVO servicoTaxa = servicosDAO.findByPK(codServico);
         			if(servicoTaxa != null) {
         				if(servicoTaxa.asBigDecimal("AD_CODSERVTAXAIMP") != null) {
         					codServico = servicoTaxa.asBigDecimal("AD_CODSERVTAXAIMP");
         				}
         			}
         		}
         		
         		if("U".equals(linha.getCampo("PERIODICIDADE").toString()) && ((BigDecimal )linha.getCampo("CODSERVCORP")).compareTo(new BigDecimal(29)) == 0) {
         			codServico = new BigDecimal(23);
         		}
         		
         		if("U".equals(linha.getCampo("PERIODICIDADE").toString()) && ((BigDecimal )linha.getCampo("CODSERVCORP")).compareTo(new BigDecimal(15)) == 0) {
         			codServico = new BigDecimal(169);
         		}
         		
         		DynamicVO topVO = ComercialUtils.getTipoOperacao(retornaTipoOperacao(codEmpresa, codServico));
         		
         		BigDecimal codParc = retornaParceiro((String) linha.getCampo("CNPJCLIENTE"));
         		
         		nunotaModeloVO = (DynamicVO) dwfFacade.getDefaultValueObjectInstance(DynamicEntityNames.CABECALHO_NOTA);

         		nunotaModeloVO.setProperty("CODTIPVENDA",  tipnegVO.asBigDecimal("CODTIPVENDA"));
         		nunotaModeloVO.setProperty("DHTIPVENDA", tipnegVO.asTimestamp("DHALTER"));
         		
         		nunotaModeloVO.setProperty("CODTIPOPER",  topVO.asBigDecimal("CODTIPOPER"));
         		nunotaModeloVO.setProperty("DHTIPOPER", topVO.asTimestamp("DHALTER"));
         		nunotaModeloVO.setProperty("TIPMOV", topVO.asString("TIPMOV"));
         		
         		nunotaModeloVO.setProperty("DTNEG", TimeUtils.getNow());
         		nunotaModeloVO.setProperty("DTMOV", TimeUtils.getNow());

         		BigDecimal natureza = retornaNat(codEmpresa, topVO.asBigDecimal("CODTIPOPER"), codServico);
         		BigDecimal centroResultado = retornaCentroResultado(codEmpresa, topVO.asBigDecimal("CODTIPOPER"), codServico);

         		nunotaModeloVO.setProperty("CODNAT", natureza);
         		nunotaModeloVO.setProperty("CODCENCUS", centroResultado);
         		nunotaModeloVO.setProperty("AD_CODOPERFIN", linha.getCampo("CODOPERFIN"));
         		nunotaModeloVO.setProperty("CODEMP", codEmpresa);
         		nunotaModeloVO.setProperty("CODPARC",  codParc);
         		nunotaModeloVO.setProperty("SERIENOTA", retornaSerieNota(topVO.asBigDecimal("CODTIPOPER")));

         		
         		Collection<PrePersistEntityState> cabNota = new ArrayList<PrePersistEntityState>();
         		PrePersistEntityState cabPreState = PrePersistEntityState.build(dwfFacade, DynamicEntityNames.CABECALHO_NOTA, nunotaModeloVO);
         		cabPreState.getNewVO();
         		cabNota.add(cabPreState);
         		
         		BarramentoRegra bregra = cacHelper.incluirAlterarCabecalho(sctx, cabPreState);
         		
         		DynamicVO newcabVO = bregra.getState().getNewVO();
         		BigDecimal nunotaCab = newcabVO.asBigDecimal("NUNOTA");
         		
         		Collection<PrePersistEntityState> itensNota = new ArrayList<PrePersistEntityState>();
         		DynamicVO itemVO = (DynamicVO) dwfFacade.getDefaultValueObjectInstance("ItemNota");
         		
         		BigDecimal precoOriginal = (BigDecimal) linha.getCampo("PRECO");
         		BigDecimal valorServico = retornaValorGrossup(precoOriginal, codEmpresa);
         		BigDecimal vlrReajuste = valorServico.subtract(precoOriginal);

         		itemVO.setProperty("NUNOTA", nunotaCab);
         		itemVO.setProperty("CODPROD", codServico);
         		itemVO.setProperty("QTDNEG", new BigDecimal(1));
         		itemVO.setProperty("VLRUNIT", valorServico);				

         		PrePersistEntityState itePreState = PrePersistEntityState.build(dwfFacade, "ItemNota", itemVO);
         		itePreState.getNewVO();
         		itensNota.add(itePreState);
         		
         		cacHelper.incluirAlterarItem(newcabVO.asBigDecimal("NUNOTA"), sctx, itensNota, true);
         		
         		ImpostosHelpper imposto = new ImpostosHelpper();
         		imposto.forcaRecalculoBaseISS(true);
         		imposto.calcularISS(nunotaCab);
         		imposto.calcularIRF(nunotaCab);
         		imposto.calcularImpostos(nunotaCab);
         		
         		NativeSql nativeSql = new NativeSql(dwfFacade.getJdbcWrapper());
         		nativeSql.setNamedParameter("NUNOTA", nunotaCab);
         		nativeSql.executeUpdate("DELETE FROM TGFFIN WHERE NUNOTA = :NUNOTA");
				
				BarramentoRegra barramentoConfirmacao = BarramentoRegra.build(CentralFaturamento.class, "regrasConfirmacaoSilenciosa.xml", AuthenticationInfo.getCurrent());
				
				ConfirmacaoNotaHelper.confirmarNota(nunotaCab, barramentoConfirmacao);
         		
         		linha.setCampo("NUNOTA", nunotaCab);
         		linha.setCampo("VLRREAJUSTE", vlrReajuste);

         } catch (Exception e) {
             System.out.println("br.com.sankhya.metro.faturamentoscorporate.gerarFaturVORTX()" + e.getMessage());
             throw e;
         }
	}
    
	public static boolean deveGerarNota(Registro linha) {
    	if((linha.getCampo("PERIODICIDADE").equals("U") || linha.getCampo("DTPRIMEIROFATUR") != null) && linha.getCampo("NUMNOTA") == null) {
    		return true;
    	}
    	return false;
    }
    
    public static void validaNotas(Registro linha) throws Exception{
    	
        JapeWrapper parceiroDAO = JapeFactory.dao(DynamicEntityNames.PARCEIRO);
		BigDecimal codEmpresa = linha.getCampo("UNIDADENEGOCIO") == null ? new BigDecimal(28) : (BigDecimal) linha.getCampo("UNIDADENEGOCIO");
		BigDecimal codServico = retornaServico((BigDecimal) linha.getCampo("CODSERVCORP"));
		
		if(linha.getCampo("DTPRIMEIROFATUR") != null) {
			DynamicVO servicoTaxa = servicosDAO.findByPK(codServico);
			if(servicoTaxa != null) {
				if(servicoTaxa.asBigDecimal("AD_CODSERVTAXAIMP") != null) {
					codServico = servicoTaxa.asBigDecimal("AD_CODSERVTAXAIMP");
				}
			}
		}
		
		if("U".equals(linha.getCampo("PERIODICIDADE").toString()) && ((BigDecimal )linha.getCampo("CODSERVCORP")).compareTo(new BigDecimal(29)) == 0) {
			codServico = new BigDecimal(23);
		}
		
		if(linha.getCampo("NUMNOTA") != null) {
			throw new Exception("Nota já foi gerada!");
		}
		
		if(linha.getCampo("CODOPERFIN") == null) {
			throw new Exception("Operação Financeira em branco!");
		}
		
		if("N".equals(linha.getCampo("FATURAVEL"))) {
			throw new Exception("Data de corte do parceiro não permite o faturamento, verifique o cadastro de parceiros!");
		}
		
		if(retornaParceiro((String) linha.getCampo("CNPJCLIENTE")) == null) {
			throw new Exception("Parceiro não encontrado, verifique o CNPJ no cadastro de parceiros!");
		}
		
		DynamicVO parceiroVO = parceiroDAO.findByPK(retornaParceiro((String) linha.getCampo("CNPJCLIENTE")));
		
		if(retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")) == null) {
			throw new Exception("Serviço não encontrado, verifique o cadastro de serviços!");
		}
		
		BigDecimal tipoOperacao = retornaTipoOperacao(codEmpresa, codServico);
		
		if(tipoOperacao == null) {
			throw new Exception("Tipo de Operação não encontrado, verifique o cadastro de serviços!");
		};
		
		if(retornaNat(codEmpresa, tipoOperacao, codServico)  == null) {
			throw new Exception("Natureza não encontrada, verifique o cadastro de serviços!");
		}
		
		if(retornaCentroResultado(codEmpresa, tipoOperacao, codServico)  == null) {
			throw new Exception("Centro de Resultado não encontrado, verifique o cadastro de serviços!");
		}
		
        if(parceiroVO.asBigDecimal("AD_DTCORTE_FAT") != null) {
        	if(!podeFaturDataCorte(parceiroVO.asBigDecimal("AD_DTCORTE_FAT"))) {
        		throw new Exception("Data de Corte do Faturamento do parceiro " + parceiroVO.asString("NOMEPARC")
                + " não permite o faturamento. Verificar no Cadastro de Parceiros.");
        	}
        }

		if(linha.getCampo("PRECO") == null) {
			throw new Exception("Campo PRECO em branco!");
		}
		
		
		if(retornaSerieNota(tipoOperacao) == null) {
			throw new Exception("SÉRIE(1/REC) da nota não foi encontrada!");
		}

    }
    
	public static boolean deveGerarContrato(Registro linha) {
    	if(!linha.getCampo("PERIODICIDADE").equals("U") || linha.getCampo("DTPRIMEIROFATUR") != null && linha.getCampo("NROCONTRATO") == null) {
    		return true;
    	}
    	return false;
    }
	
    
    public static void validaContratos(Registro linha) throws Exception{
    	JapeWrapper parceiroDAO = JapeFactory.dao(DynamicEntityNames.PARCEIRO);
    	JapeWrapper contatoDAO = JapeFactory.dao(DynamicEntityNames.CONTATO);


		if(linha.getCampo("CODOPERFIN") == null) {
			throw new Exception("Operação Financeira em branco!");
		}
		
		if(retornaParceiro((String) linha.getCampo("CNPJCLIENTE")) == null) {
			throw new Exception("Parceiro não encontrado, verifique o CNPJ no cadastro de parceiros!");
		}
		
		DynamicVO parceiroVO = parceiroDAO.findByPK(retornaParceiro((String) linha.getCampo("CNPJCLIENTE")));
		DynamicVO contatoVO = contatoDAO.findOne("CODPARC = ? AND ATIVO = 'S'",parceiroVO.asBigDecimal("CODPARC"));
		
		if(contatoVO == null) {
			throw new Exception("Não existe um contato ativo para este parceiro, verifique o cadastro de parceiros!");
		}
		
		if(retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")) == null) {
			throw new Exception("Serviço não encontrado, verifique o cadastro de serviços!");
		}
		
		if(linha.getCampo("CODMOEDA") == null) {
			throw new Exception("Operação Financeira em branco!");
		}
		
		if(linha.getCampo("DTCONTRATO") == null) {
			throw new Exception("Data do Contrato em branco!");
		}
		
		
		if(linha.getCampo("DTTERMINO") == null) {
			throw new Exception("Data do Término do Contrato em branco!");
		}
			
    }
    
    public static void gerarContrato(Registro linha, BigDecimal codUsu) throws Exception {
        SessionHandle hnd = null;

    	JapeWrapper contratoDAO = JapeFactory.dao(DynamicEntityNames.CONTRATO);
    	JapeWrapper parceiroDAO = JapeFactory.dao(DynamicEntityNames.PARCEIRO);
    	JapeWrapper contatoDAO = JapeFactory.dao(DynamicEntityNames.CONTATO);
    	JapeWrapper prodServConDAO = JapeFactory.dao("ProdutoServicoContrato");
    	JapeWrapper precoConDAO = JapeFactory.dao("PrecoContrato");
    	JapeWrapper ocorrenciaConDAO = JapeFactory.dao("OcorrenciaContrato");

		DynamicVO parceiroVO = parceiroDAO.findByPK(retornaParceiro((String) linha.getCampo("CNPJCLIENTE")));
		DynamicVO contatoVO = contatoDAO.findOne("CODPARC = ? AND ATIVO = 'S'",parceiroVO.asBigDecimal("CODPARC"));
		
		
		BigDecimal codEmpresa = linha.getCampo("UNIDADENEGOCIO") == null ? new BigDecimal(4) : (BigDecimal) linha.getCampo("UNIDADENEGOCIO");
		BigDecimal tipoOperacao = retornaTipoOperacao(codEmpresa, retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")));
		BigDecimal natureza = retornaNat(codEmpresa, tipoOperacao, retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")));
		BigDecimal centroResultado = retornaCentroResultado(codEmpresa, tipoOperacao, retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")));
		BigDecimal valorServico = retornaValorGrossup((BigDecimal) linha.getCampo("PRECO"), codEmpresa);
		
		try {
        			DynamicVO contratoCriado = contratoDAO.create()
     					   .set("DTCONTRATO", linha.getCampo("DTCONTRATO"))
     					   .set("CODEMP", new BigDecimal(4))
     					   .set("CODPARC", parceiroVO.asBigDecimal("CODPARC"))
     					   .set("CODNAT", natureza)
     					   .set("DTBASEREAJ", retornaDtBaseReajuste((Timestamp) linha.getCampo("DTCONTRATO")))
     					   .set("CODMOEDA", linha.getCampo("CODMOEDA"))
     					   .set("FREQREAJ", new BigDecimal(12))
     					   .set("PRAZOVENCTO", new BigDecimal(30))
     					   .set("RECDESP", new BigDecimal(1))
     					   .set("CODCENCUS", centroResultado)
     					   .set("TIPOTITULO", new BigDecimal(4))
     					   .set("DTTERMINO", (Timestamp) linha.getCampo("DTTERMINO"))
     					   .set("CODCONTATO", contatoVO.asBigDecimal("CODCONTATO")) 
     					   .set("CODUSU", codUsu)
     					   .set("TOPFATURCON", tipoOperacao)
     					   .set("AD_CODOPERFIN", linha.getCampo("CODOPERFIN"))
     					   .set("CODTIPVENDA", new BigDecimal(25))
     					   .set("TIPO", linha.getCampo("PERIODICIDADE"))
     					   .set("DTREFPROXFAT", calcularDataReferencia((Timestamp)linha.getCampo("DTCONTRATO"), (String)linha.getCampo("PERIODICIDADE")))
     					   .save();

     						BigDecimal numeroContrato = contratoCriado.asBigDecimal("NUMCONTRATO"); 
     						
     			        	
     			        	prodServConDAO.create()
     			        	.set("NUMCONTRATO", numeroContrato)
     			        	.set("CODPROD", retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")))
     			        	.set("IMPRNOTA", "S")
     			        	.set("IMPROS", "N")
     			        	.set("PRODPRINC", "N")
     			        	.set("QTDMESES", new BigDecimal(0))
     			        	.set("SITPROD", "A")
     			        	.set("VLRUNIT", valorServico)
     			        	.set("LIMITANTE", "N")
     			        	.set("QTDEPREVISTA", new BigDecimal(1))
     			        	.save();
     			        	
     			        	precoConDAO.create()
     			        	.set("NUMCONTRATO", numeroContrato)
     			        	.set("CODPROD", retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")))
     			        	.set("CODSERV", retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")))
     			        	.set("REFERENCIA",(Timestamp) linha.getCampo("DTCONTRATO"))
     			        	.set("VALOR", valorServico)
     			        	.save();
     			        	
     			        	ocorrenciaConDAO.create()
     			        	.set("NUMCONTRATO", numeroContrato)
     			        	.set("CODPROD", retornaServico((BigDecimal) linha.getCampo("CODSERVCORP")))
     			        	.set("CODCONTATO", contatoVO.asBigDecimal("CODCONTATO"))
     			        	.set("CODOCOR", new BigDecimal(1))
     			        	.set("CODPARC", parceiroVO.asBigDecimal("CODPARC"))
     			        	.set("CODUSU", codUsu)
     			        	.set("DESCRICAO", "ATIVACAO")
     			        	.set("DTOCOR", TimeUtils.getNow())
     			        	.save();
     			        	
     			        	linha.setCampo("NROCONTRATO", numeroContrato);

        } catch (Exception e) {
			System.out.println("Erro na geração do contrato, contate o responsável: Metropolitana/Gustavo: "+e.getMessage());
			e.printStackTrace();
			throw new Exception("Erro na geração do contrato -> "+e.getMessage());
        }
    }
    
    
    private static BigDecimal retornaNat(BigDecimal codEmp, BigDecimal tipoOperacao, BigDecimal codProd) throws Exception {
    	JapeWrapper natServicosDAO = JapeFactory.dao("AD_FATURNATCENCUS");
    	
    	DynamicVO natServicos = natServicosDAO.findOne("CODEMP = ? AND CODTIPOPER = ? AND CODPROD = ?", codEmp, tipoOperacao, codProd);
    	
    	return natServicos != null ? natServicos.asBigDecimal("CODNAT") : null;
    	
    }
    
    private static BigDecimal retornaCentroResultado(BigDecimal codEmp, BigDecimal tipoOperacao, BigDecimal codProd) throws Exception {
    	JapeWrapper CencusServicosDAO = JapeFactory.dao("AD_FATURNATCENCUS");
    	
    	DynamicVO CodCencusServicos = CencusServicosDAO.findOne("CODEMP = ? AND CODTIPOPER = ? AND CODPROD = ?", codEmp, tipoOperacao, codProd);
    	
    	return CodCencusServicos !=  null ? CodCencusServicos.asBigDecimal("CODCENCUS") : null;
    	
    }
    
    private static BigDecimal retornaTipoOperacao(BigDecimal codEmp, BigDecimal codProd) throws Exception {
    	JapeWrapper topServicosDAO = JapeFactory.dao("AD_FATURNATCENCUS");
    	
    	DynamicVO topServicosVO = topServicosDAO.findOne("CODEMP = ? AND CODPROD = ?", codEmp, codProd);
    	
    	return topServicosVO !=  null ? topServicosVO.asBigDecimal("CODTIPOPER") : null;
    	
    }
    
    public static boolean podeFaturDataCorte(BigDecimal DtcorteFat) {
        if (DtcorteFat == null) {
            return true;
        }
        int diaAtual = LocalDate.now().getDayOfMonth();
        int diaCorte = DtcorteFat.intValue();
        return diaAtual <= diaCorte;
    }
    
    public static BigDecimal retornaParceiro(String cnpj) throws Exception {
    	JapeWrapper parceiroDAO = JapeFactory.dao(DynamicEntityNames.PARCEIRO);
    	DynamicVO parceiroVO = parceiroDAO.findOne("CGC_CPF = ?", cnpj);
    	
    	return parceiroVO != null ? parceiroVO.asBigDecimal("CODPARC") : null;

    }
    
    public static BigDecimal retornaServico(BigDecimal codServCorporate) throws Exception {
        JapeWrapper servicosDAO = JapeFactory.dao(DynamicEntityNames.SERVICO);
        
        Collection<DynamicVO> servicos = servicosDAO.find("AD_CODCORPORATE IS NOT NULL");
        
        for (DynamicVO servicoVO : servicos) {
            String codigosCorporate = servicoVO.asString("AD_CODCORPORATE");
            if (codigosCorporate != null && !codigosCorporate.isEmpty()) {
                String[] codigos = codigosCorporate.split("\\s*,\\s*");
                for (String codigo : codigos) {
                    if (codigo.equals(codServCorporate.toPlainString())) {
                        return servicoVO.asBigDecimal("CODPROD");
                    }
                }
            }
        }
        
        return null;
    }
    
    public static BigDecimal retornaValorGrossup(BigDecimal preco, BigDecimal codEmp) throws Exception{
		EntityFacade dwfFacade = EntityFacadeFactory.getDWFFacade();

        JapeSession.SessionHandle hnd = null;
    	JapeWrapper grossupDAO = JapeFactory.dao("AD_GROSSUPEMP");
    	DynamicVO grossupVO = grossupDAO.findOne("CODEMP = ?",codEmp);
    	final BigDecimal[] vlrPreco = new BigDecimal[1];    	
    	if(grossupVO != null) {
            EntityFacade dwf = EntityFacadeFactory.getDWFFacade();
     	       NativeSql nativeSql = new NativeSql(dwf.getJdbcWrapper());
     	        
     	        nativeSql.cleanParameters();
     	        nativeSql.setNamedParameter("CODEMP", codEmp);
     	        ResultSet  queryGrossup = nativeSql.executeQuery("SELECT SUM(GRO.VALOR) AS TOTAL_ALIQUOTA \r\n" + 
     	        		"FROM AD_GROSSUPEMP GRO \r\n" + 
     	        		"WHERE GRO.CODEMP = :CODEMP\r\n" + 
     	        		"AND (GRO.DTINICIO <= GETDATE() AND (GRO.DTFIM IS NULL OR GRO.DTFIM >= GETDATE()))");
     	        if (queryGrossup.next()) {
     	            BigDecimal totalAliquota = queryGrossup.getBigDecimal("TOTAL_ALIQUOTA");
     	            if (totalAliquota != null && totalAliquota.compareTo(BigDecimal.ZERO) > 0) {
     	                BigDecimal divisor = BigDecimal.ONE.subtract(totalAliquota.divide(new BigDecimal(100), 10, RoundingMode.HALF_UP));
     	                vlrPreco[0] = preco.divide(divisor, 2, RoundingMode.HALF_UP);
     	            }
     	        }  	
    	}
        return vlrPreco[0];
    }
    
    public static Timestamp retornaDtBaseReajuste(Timestamp dtContrato) {
    	  return dtContrato == null ? null : Timestamp.valueOf(dtContrato.toLocalDateTime().withDayOfMonth(1));
    }
    
    public static String retornaSerieNota(BigDecimal codTipOper) throws Exception {
    	JapeWrapper cabDAO = JapeFactory.dao(DynamicEntityNames.CABECALHO_NOTA);
    	DynamicVO cabVO = cabDAO.findOne("CODTIPOPER = ?", codTipOper);
    	
    	if(cabVO != null) {
        	return cabVO.asString("SERIENOTA") != null ? cabVO.asString("SERIENOTA") : null;
    	}
    	return null;
    }
    
    public static Timestamp calcularDataReferencia(Timestamp dtContrato, String periodicidade) throws Exception {
        LocalDate dataContrato = TimeUtils.getNow().toLocalDateTime().toLocalDate();

        LocalDate primeiroDiaProximoMes = dataContrato.plusMonths(1).withDayOfMonth(1);
        LocalDate dataReferencia;

        switch (periodicidade) {
        case "M": 
            dataReferencia = primeiroDiaProximoMes;
            break;
        case "B": 
            dataReferencia = primeiroDiaProximoMes.plusMonths(1);
            break;
        case "T": 
            dataReferencia = primeiroDiaProximoMes.plusMonths(2);
            break;
        case "Q": 
            dataReferencia = primeiroDiaProximoMes.plusMonths(3);
            break;
        case "S": 
            dataReferencia = primeiroDiaProximoMes.plusMonths(5);
            break;
        case "A": 
            dataReferencia = primeiroDiaProximoMes.plusMonths(11);
            break;
        case "L": 
            return null;
                
            default:
                throw new Exception("Periodicidade desconhecida: " + periodicidade);
        }
        return Timestamp.valueOf(dataReferencia.atStartOfDay());

    }
    

    

}
