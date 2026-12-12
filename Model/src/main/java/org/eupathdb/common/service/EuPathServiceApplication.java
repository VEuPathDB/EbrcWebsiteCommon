package org.eupathdb.common.service;

import java.util.Set;

import org.eupathdb.common.service.announce.SiteMessagesService;
import org.eupathdb.common.service.brc.BrcService;
import org.eupathdb.common.service.contact.ContactUsService;
import org.eupathdb.common.service.filter.requestthrottle.UserRequestThrottleFilter;
import org.eupathdb.common.service.payment.CyberSourceCaptureContextService;
import org.eupathdb.common.service.payment.CyberSourceFormService;
import org.eupathdb.common.service.payment.CyberSourcePaymentService;
import org.eupathdb.common.service.payment.PaymentReceiptService;
import org.eupathdb.common.service.publicstrats.InvalidPublicStratsEmailerService;
import org.eupathdb.common.service.sitemap.SitemapService;
import org.eupathdb.common.service.testrunner.TestRunnerService;
import org.gusdb.fgputil.SetBuilder;
import org.gusdb.wdk.service.WdkServiceApplication;
import org.gusdb.wdk.service.provider.ExceptionMapper;

public class EuPathServiceApplication extends WdkServiceApplication {

  @Override
  public Set<Class<?>> getClasses() {
    return new SetBuilder<Class<?>>()
    .addAll(super.getClasses())
    .add(BrcService.class)
    .add(ContactUsService.class)
    .add(SiteMessagesService.class)
    .add(SitemapService.class)
    .add(TestRunnerService.class)
    .add(InvalidPublicStratsEmailerService.class)
    .add(BlastFormInternalValuesService.class)
    .add(UserProfileVocabulariesService.class)
    .add(CyberSourceFormService.class)
    .add(CyberSourceCaptureContextService.class)
    .add(CyberSourcePaymentService.class)
    .add(PaymentReceiptService.class)
    .add(RawFileDownloadService.class)
    .add(ConfigurableRedirectsService.class)
    .add(PubMedProxyService.class)
    .add(UserRequestThrottleFilter.class)
    .add(UserRequestThrottleMetaService.class)
    .add(SleepService.class) // TODO: remove after throttling testing is complete!
    .replace(ExceptionMapper.class, EbrcExceptionMapper.class)
    .toSet();
  }
}
