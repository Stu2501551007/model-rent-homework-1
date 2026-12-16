package pu.fmi.modelrent.homework.hw2;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pu.fmi.modelrent.exception.ModelRentException;
import pu.fmi.modelrent.external.BillingService;
import pu.fmi.modelrent.external.NotificationService;
import pu.fmi.modelrent.external.PaymentDeclinedException;
import pu.fmi.modelrent.model.Client;
import pu.fmi.modelrent.model.Job;
import pu.fmi.modelrent.model.enums.JobStatus;
import pu.fmi.modelrent.model.enums.Role;
import pu.fmi.modelrent.repository.ModelRepository;
import pu.fmi.modelrent.service.JobService;
import pu.fmi.modelrent.service.PriceCalculator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Домашна работа 2: Поддръжката на ModelRent.
 *
 * <p>Всички тестове от домашното се пишат в този клас. Полетата, анотациите, {@code @BeforeEach} и
 * помощните методи ги добавяте вие. Пример за тест към тикет: {@link TicketExampleTest}.
 */
@ExtendWith(MockitoExtension.class)
class JobServiceTicketsTest {

  @Mock
  private BillingService billingService;

  @Mock
  private NotificationService notificationService;

  private JobService jobService;

  @BeforeEach
  void setUp() {
    jobService = new JobService(
            new ModelRepository(),
            new PriceCalculator(),
            notificationService,
            billingService
    );
  }
  // ==================== Част 1. Тестът, на който никой не вярва ====================

  // 1а. Пуснете теста completeJobTest. Той се изпълнява 50 пъти, всички опити едновременно.
  //     Обяснете защо е бавен и защо понякога пада:
  //     напишете отговора като коментар над вашия тест от 1б.

  // 1б. Вашият тест: бърз и винаги с един и същ резултат.
  //     Когато е готов, изтрийте completeJobTest.

  //      При 50 изпълнения 4 се провалят с ModelRentException:
  // Payment declined, а показаните успешни опити отнемат около 2 секунди.
  // Тестът е бавен, защото BillingService и NotificationService
  // използват Thread.sleep() за симулиране на забавяне.
  // Тестът е нестабилен защото BillingService хвърля
  // изключение на случаен принцип с вероятност 10%.
  // По подходящо е да се направи mock object който да симулира
  // успешна банкова транзакция за тестването.

  @Test
  void completeJobSuccessfullyTest() {

    // Arrange
    Client ana = new Client("Ана", Role.STUDENT);

    Job job = jobService.submitJob(
            ana, "maritsa-small-1", 10_000
    );

    jobService.startJob(job.getId());

    // Act
    jobService.completeJob(job.getId());

    // Assert
    assertThat(job.getStatus())
            .isEqualTo(JobStatus.COMPLETED);

    assertThat(job.getModel().isBusy())
            .isFalse();

    assertThat(ana.getUsedTokensThisMonth())
            .isEqualTo(10_000L);

    verify(billingService, times(1))
            .charge(ana, job.getPrice());

    verifyNoMoreInteractions(billingService);

    verify(notificationService, times(1))
            .send(ana, "Job #1 completed");
  }

  // ==================== Част 2. Пощенската кутия: основателно или не? ====================

  // Тикет #101: НЕОСНОВАТЕЛНО - задачата остава RUNNING
  // и моделът е зает, но токените не се изразходват и не се изпраща имейл.
  @Test
  void testTicket101PaymentDeclined() {

    // Arrange
    Client ana = spy(new Client("Ана", Role.STUDENT));

    Job job = jobService.submitJob(
            ana, "maritsa-small-1", 10_000
    );

    jobService.startJob(job.getId());

    doThrow(new PaymentDeclinedException("Card declined"))
            .when(billingService)
            .charge(ana, job.getPrice());

    // Act + Assert
    assertThatThrownBy(
            () -> jobService.completeJob(job.getId())
    )
            .isExactlyInstanceOf(ModelRentException.class)
            .hasMessage("Payment declined");

    assertThat(job.getStatus())
            .isEqualTo(JobStatus.RUNNING);

    assertThat(job.getModel().isBusy())
            .isTrue();

    assertThat(ana.getUsedTokensThisMonth())
            .isEqualTo(0L);

    verify(ana, never()).addUsedTokens(anyLong());

    verifyNoInteractions(notificationService);

    verify(billingService, times(1))
            .charge(ana, job.getPrice());
  }

  // Тикет #102: НЕОСНОВАТЕЛНО - при цена 0.00
  // не се извиква банкова услуга.
  @Test
  void testTicket102ZeroPriceNoPayment() {

    // Arrange
    Client maria = new Client("Мария", Role.PHD);

    Job job = jobService.submitJob(
            maria, "maritsa-small-1", 1
    );

    assertThat(job.getPrice())
            .isEqualByComparingTo("0.00");

    jobService.startJob(job.getId());

    // Act
    jobService.completeJob(job.getId());

    // Assert
    verify(billingService, never())
            .charge(any(), any());

    assertThat(job.getStatus())
            .isEqualTo(JobStatus.COMPLETED);

    verify(notificationService, times(1))
            .send(maria, "Job #1 completed");
  }

  // Тикет #103: НЕОСНОВАТЕЛНО - въпреки неуспешното
  // изпращане на имейл задачата е приключена
  // и клиентът е таксуван правилно.
  @Test
  void testTicket103NotificationFailure() {

    // Arrange
    Client georgi = new Client("Георги", Role.PARTNER);

    Job job = jobService.submitJob(
            georgi, "maritsa-small-1", 10_000
    );

    jobService.startJob(job.getId());

    doThrow(new RuntimeException("SMTP unavailable"))
            .when(notificationService)
            .send(georgi, "Job #1 completed");

    // Act + Assert
    assertThatNoException()
            .isThrownBy(
                    () -> jobService.completeJob(job.getId())
            );

    assertThat(job.getStatus())
            .isEqualTo(JobStatus.COMPLETED);

    assertThat(job.getModel().isBusy())
            .isFalse();

    assertThat(georgi.getUsedTokensThisMonth())
            .isEqualTo(10_000L);

    assertThat(job.getPrice())
            .isEqualByComparingTo("1.00");

    verify(billingService, times(1))
            .charge(georgi, job.getPrice());

    verify(notificationService, times(1))
            .send(georgi, "Job #1 completed");
  }

  // Тикет #104: НЕОСНОВАТЕЛНО - направени са два опита
  // за плащане, но само вторият е успешен, а токените
  // се добавят и съобщението се изпраща само веднъж.
  @Test
  void testTicket104RetryPayment() {

    // Arrange
    Client ana = spy(new Client("Ана", Role.STUDENT));

    Job job = jobService.submitJob(
            ana, "maritsa-small-1", 10_000
    );

    jobService.startJob(job.getId());

    doThrow(new PaymentDeclinedException("Card declined"))
            .doNothing()
            .when(billingService)
            .charge(ana, job.getPrice());

    // Първи опит
    assertThatThrownBy(
            () -> jobService.completeJob(job.getId())
    )
            .isExactlyInstanceOf(ModelRentException.class)
            .hasMessage("Payment declined");

    // Проверки след първия опит
    assertThat(job.getStatus())
            .isEqualTo(JobStatus.RUNNING);

    assertThat(job.getModel().isBusy())
            .isTrue();

    assertThat(ana.getUsedTokensThisMonth())
            .isEqualTo(0L);

    verify(billingService, times(1))
            .charge(ana, job.getPrice());

    verify(ana, never())
            .addUsedTokens(anyLong());

    verifyNoInteractions(notificationService);

    // Втори опит
    assertThatNoException()
            .isThrownBy(
                    () -> jobService.completeJob(job.getId())
            );

    // Проверки след втория опит
    assertThat(job.getStatus())
            .isEqualTo(JobStatus.COMPLETED);

    assertThat(job.getModel().isBusy())
            .isFalse();

    assertThat(ana.getUsedTokensThisMonth())
            .isEqualTo(10_000L);

    verify(billingService, times(2))
            .charge(ana, job.getPrice());

    verifyNoMoreInteractions(billingService);

    verify(ana, times(1))
            .addUsedTokens(10_000L);

    verify(ana, times(1))
            .addUsedTokens(anyLong());

    verify(notificationService, times(1))
            .send(ana, "Job #1 completed");

    verifyNoMoreInteractions(notificationService);
  }

  // Тикет #105: ОСНОВАТЕЛНО - въпреки че задачата
  // е безплатна, използваният токен се отчита
  // към месечната квота на клиента.
  @Test
  void testTicket105FreeJobConsumesQuota() {

    // Arrange
    Client maria = new Client("Мария", Role.PHD);

    Job job = jobService.submitJob(
            maria, "maritsa-small-1", 1
    );

    assertThat(job.getPrice())
            .isEqualByComparingTo("0.00");

    assertThat(maria.getUsedTokensThisMonth())
            .isEqualTo(0L);

    jobService.startJob(job.getId());

    // Act
    jobService.completeJob(job.getId());

    // Assert
    assertThat(job.getStatus())
            .isEqualTo(JobStatus.COMPLETED);

    assertThat(maria.getUsedTokensThisMonth())
            .isEqualTo(1L);

    verify(billingService, never())
            .charge(any(), any());
  }

}
